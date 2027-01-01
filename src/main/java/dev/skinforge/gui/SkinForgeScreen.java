package dev.skinforge.gui;

import dev.skinforge.SkinForgeClient;
import dev.skinforge.config.Assignment;
import dev.skinforge.config.OverrideResolver;
import dev.skinforge.config.ServerConfig;
import dev.skinforge.model.LoadedAsset;
import dev.skinforge.model.ModelLoader;
import dev.skinforge.render.Appearance;
import dev.skinforge.render.PlayerAppearances;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.text.Text;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.ToDoubleFunction;

/** The main menu: three tabs on the left, a live preview with display settings on the right. */
public final class SkinForgeScreen extends Screen {
    private enum Tab {
        SERVER("skinforge.tab.server"), PLAYERS("skinforge.tab.players"), LIBRARY("skinforge.tab.library");

        private final Text title;

        Tab(String key) {
            this.title = Text.translatable(key);
        }
    }

    private static final int GAP = 4;
    private static final int LINE = 18;
    private static Tab lastTab = Tab.SERVER;

    private final SkinForgeClient mod;
    private final PlayerPreview preview = new PlayerPreview();
    private Tab tab = lastTab;
    private String search = "";
    private @Nullable Target selectedPlayer;
    /** The player a library entry is being chosen for, or null when the player list is shown. */
    private @Nullable Target pickingFor;
    private @Nullable String selectedAsset;
    private @Nullable String confirmDelete;
    private double listScroll;

    private FlatList list;
    private final List<FlatSlider> sliders = new ArrayList<>();
    private int seenLibraryVersion = -1;
    private int ticks;

    private int panelX;
    private int panelY;
    private int panelWidth;
    private int panelHeight;
    private int previewX;
    private int previewWidth;
    private int previewBottom;

    public SkinForgeScreen(SkinForgeClient mod) {
        super(Text.literal("SkinForge"));
        this.mod = mod;
    }

    // ---- Layout ----

    @Override
    protected void init() {
        if (list != null) {
            listScroll = list.scroll();
        }
        sliders.clear();
        if (selectedPlayer == null) {
            selectedPlayer = Target.self(client);
        }

        panelWidth = Math.min(width - 8, 500);
        panelHeight = Math.min(height - 8, 300);
        panelX = (width - panelWidth) / 2;
        panelY = (height - panelHeight) / 2;
        previewWidth = Math.max(96, Math.min(150, panelWidth / 3));
        previewX = panelX + panelWidth - previewWidth - 8;

        int left = panelX + 8;
        int leftWidth = previewX - left - 8;
        int tabsY = panelY + 20;
        int tabWidth = (leftWidth - 2 * GAP) / 3;
        for (Tab value : Tab.values()) {
            addDrawableChild(new FlatButton(left + value.ordinal() * (tabWidth + GAP), tabsY, tabWidth, LINE, value.title,
                FlatButton.Style.TAB, () -> tab == value, () -> openTab(value)));
        }

        int footerY = panelY + panelHeight - LINE - 8;
        int pasteWidth = Math.min(leftWidth, 170);
        addDrawableChild(FlatButton.button(left, footerY, pasteWidth, LINE, Text.translatable("skinforge.button.paste"),
            () -> mod.importClipboard(importTarget())));

        int y = tabsY + LINE + GAP;
        switch (tab) {
            case SERVER -> y = initServerTab(left, y, leftWidth);
            case PLAYERS -> y = initPlayersTab(left, y, leftWidth);
            case LIBRARY -> {
                // The list uses all the space.
            }
        }
        list = addDrawableChild(new FlatList(left, y, leftWidth, footerY - GAP - y, tab.title));
        initSliders(footerY);
        rebuildRows();
        list.setScroll(listScroll);
    }

    private int initServerTab(int x, int y, int fullWidth) {
        int half = (fullWidth - GAP) / 2;
        addDrawableChild(toggle(x, y, fullWidth, "skinforge.server.enabled",
            () -> global().enabled, value -> global().enabled = value));
        y += LINE + GAP;
        addDrawableChild(toggle(x, y, half, "skinforge.server.except_self",
            () -> global().exceptSelf, value -> global().exceptSelf = value));
        addDrawableChild(toggle(x + half + GAP, y, fullWidth - half - GAP, "skinforge.server.except_friends",
            () -> global().exceptFriends, value -> global().exceptFriends = value));
        y += LINE + GAP;
        addDrawableChild(toggle(x, y, half, "skinforge.server.hide_armor",
            () -> mod.config().server().hideArmor, value -> mod.config().server().hideArmor = value));
        addDrawableChild(FlatButton.button(x + half + GAP, y, fullWidth - half - GAP, LINE, Text.translatable("skinforge.button.reset"), () -> {
            mod.reset(Target.GLOBAL);
            rebuildRows();
        }));
        return y + LINE + GAP;
    }

    private int initPlayersTab(int x, int y, int fullWidth) {
        if (pickingFor != null) {
            addDrawableChild(FlatButton.button(x, y, fullWidth, LINE, Text.translatable("skinforge.players.back", pickingFor.name()), () -> {
                pickingFor = null;
                listScroll = 0;
                clearAndInit();
            }));
            return y + LINE + GAP;
        }
        TextFieldWidget field = new TextFieldWidget(textRenderer, x, y, fullWidth, LINE, Text.translatable("skinforge.players.search"));
        field.setPlaceholder(Text.translatable("skinforge.players.search").withColor(Theme.DISABLED));
        field.setMaxLength(64);
        field.setText(search);
        field.setChangedListener(text -> {
            search = text;
            rebuildRows();
        });
        addDrawableChild(field);
        return y + LINE + GAP;
    }

    private void initSliders(int footerY) {
        int y = footerY - 3 * (LINE + GAP);
        previewBottom = y - GAP;
        addSlider(y, Assignment.MIN_SCALE, Assignment.MAX_SCALE, 0.05, 1.0, a -> a.scale, (a, v) -> a.scale = v.floatValue(), "skinforge.slider.scale");
        addSlider(y + LINE + GAP, Assignment.MIN_Y_OFFSET, Assignment.MAX_Y_OFFSET, 0.05, 0.0, a -> a.yOffset, (a, v) -> a.yOffset = v.floatValue(), "skinforge.slider.offset");
        addSlider(y + 2 * (LINE + GAP), 0.0, 1.0, 0.05, 0.0, a -> a.glow, (a, v) -> a.glow = v.floatValue(), "skinforge.slider.glow");
        addDrawableChild(FlatButton.button(previewX, footerY, previewWidth, LINE, Text.translatable("skinforge.button.reset_display"), () -> {
            Assignment assignment = mod.assignment(importTarget());
            if (assignment != null) {
                assignment.resetDisplay();
                mod.config().markServerDirty();
            }
        }));
    }

    private void addSlider(int y, double min, double max, double step, double fallback,
                           ToDoubleFunction<Assignment> getter, BiConsumer<Assignment, Double> setter, String key) {
        FlatSlider slider = new FlatSlider(previewX, y, previewWidth, LINE, min, max, step,
            () -> {
                Assignment assignment = mod.assignment(importTarget());
                return assignment == null ? fallback : getter.applyAsDouble(assignment);
            },
            value -> {
                Assignment assignment = mod.assignment(importTarget());
                if (assignment != null) {
                    setter.accept(assignment, value);
                    mod.config().markServerDirty();
                }
            },
            value -> Text.translatable(key, String.format(Locale.ROOT, key.endsWith("glow") ? "%.0f%%" : "%.2f", key.endsWith("glow") ? value * 100.0 : value)));
        sliders.add(addDrawableChild(slider));
    }

    private FlatButton toggle(int x, int y, int toggleWidth, String key, java.util.function.BooleanSupplier getter,
                              java.util.function.Consumer<Boolean> setter) {
        return new FlatButton(x, y, toggleWidth, LINE, Text.translatable(key), FlatButton.Style.SWITCH, getter, () -> {
            setter.accept(!getter.getAsBoolean());
            mod.config().markServerDirty();
        });
    }

    private ServerConfig.GlobalOverride global() {
        return mod.config().server().global;
    }

    private void openTab(Tab value) {
        tab = value;
        lastTab = value;
        pickingFor = null;
        confirmDelete = null;
        listScroll = 0;
        if (list != null) {
            list.setScroll(0);
        }
        clearAndInit();
    }

    // ---- Content ----

    /** What new files, pasted links and the sliders act on. */
    public @Nullable Target importTarget() {
        return switch (tab) {
            case SERVER -> Target.GLOBAL;
            case PLAYERS -> pickingFor != null ? pickingFor : selectedPlayer;
            case LIBRARY -> Target.self(client);
        };
    }

    private void rebuildRows() {
        if (list == null) {
            return;
        }
        switch (tab) {
            case SERVER -> list.setRows(pickRows(Target.GLOBAL), Text.translatable("skinforge.library.empty"));
            case PLAYERS -> {
                if (pickingFor != null) {
                    list.setRows(pickRows(pickingFor), Text.translatable("skinforge.library.empty"));
                } else {
                    list.setRows(playerRows(), Text.translatable("skinforge.players.empty"));
                }
            }
            case LIBRARY -> list.setRows(libraryRows(), Text.translatable("skinforge.library.empty"));
        }
        seenLibraryVersion = mod.models().libraryVersion();
    }

    /** The cache as a picker: clicking a row applies it. */
    private List<FlatList.Row> pickRows(Target target) {
        Assignment current = mod.assignment(target);
        List<FlatList.Row> rows = new ArrayList<>();
        for (ModelLoader.LibraryFile file : mod.models().library()) {
            Runnable pick = () -> {
                mod.apply(target, file.name());
                rebuildRows();
            };
            rows.add(new FlatList.Row(Text.literal(file.name()), describe(file),
                current != null && file.name().equals(current.asset), null, pick, List.of()));
        }
        return rows;
    }

    private List<FlatList.Row> playerRows() {
        if (client.getNetworkHandler() == null) {
            return List.of();
        }
        String filter = search.strip().toLowerCase(Locale.ROOT);
        List<PlayerListEntry> players = client.getNetworkHandler().getPlayerList().stream()
            .filter(entry -> entry.getProfile().name().toLowerCase(Locale.ROOT).contains(filter))
            .sorted(Comparator.comparing((PlayerListEntry entry) -> !entry.getProfile().id().equals(mod.selfUuid()))
                .thenComparing(entry -> entry.getProfile().name(), String.CASE_INSENSITIVE_ORDER))
            .toList();

        List<FlatList.Row> rows = new ArrayList<>();
        for (PlayerListEntry entry : players) {
            Target target = new Target(entry.getProfile().id(), entry.getProfile().name());
            boolean self = target.uuid().equals(mod.selfUuid());
            boolean friend = mod.config().friends().contains(target.uuid(), target.name());
            List<FlatList.Action> actions = new ArrayList<>();
            actions.add(new FlatList.Action(Text.translatable("skinforge.button.choose"), Theme.TEXT, () -> {
                selectedPlayer = target;
                pickingFor = target;
                listScroll = 0;
                list.setScroll(0);
                clearAndInit();
            }));
            if (!self) {
                actions.add(new FlatList.Action(Text.translatable(friend ? "skinforge.button.unfriend" : "skinforge.button.friend"),
                    friend ? Theme.GOLD : Theme.TEXT, () -> {
                        mod.config().friends().toggle(target.uuid(), target.name());
                        mod.config().markFriendsDirty();
                        rebuildRows();
                    }));
            }
            actions.add(new FlatList.Action(Text.translatable("skinforge.button.reset_short"), Theme.DANGER, () -> {
                mod.reset(target);
                rebuildRows();
            }));
            rows.add(new FlatList.Row(Text.literal(target.name()), describe(target),
                selectedPlayer != null && target.uuid().equals(selectedPlayer.uuid()), entry.getSkinTextures(), () -> {
                    selectedPlayer = target;
                    rebuildRows();
                }, actions));
        }
        return rows;
    }

    private List<FlatList.Row> libraryRows() {
        List<FlatList.Row> rows = new ArrayList<>();
        for (ModelLoader.LibraryFile file : mod.models().library()) {
            boolean confirming = file.name().equals(confirmDelete);
            List<FlatList.Action> actions = List.of(
                new FlatList.Action(Text.translatable("skinforge.button.apply_self"), Theme.TEXT, () -> {
                    Target self = Target.self(client);
                    if (self != null) {
                        mod.apply(self, file.name());
                        selectedAsset = file.name();
                        rebuildRows();
                    }
                }),
                new FlatList.Action(Text.translatable(confirming ? "skinforge.button.delete_confirm" : "skinforge.button.delete"), Theme.DANGER, () -> {
                    if (confirming) {
                        confirmDelete = null;
                        selectedAsset = null;
                        mod.deleteAsset(file.name());
                    } else {
                        confirmDelete = file.name();
                    }
                    rebuildRows();
                }));
            rows.add(new FlatList.Row(Text.literal(file.name()), describe(file), file.name().equals(selectedAsset), null, () -> {
                selectedAsset = file.name();
                confirmDelete = null;
                rebuildRows();
            }, actions));
        }
        return rows;
    }

    private Text describe(ModelLoader.LibraryFile file) {
        return mod.models().hasFailed(file.name())
            ? Text.translatable("skinforge.library.broken")
            : Text.translatable("skinforge.type." + file.type().name().toLowerCase(Locale.ROOT));
    }

    private Text describe(Target player) {
        OverrideResolver.Result result = OverrideResolver.resolve(mod.config().server(), mod.config().friends(),
            player.uuid(), player.name(), mod.selfUuid());
        return switch (result.source()) {
            case PLAYER -> Text.literal(result.assignment().asset);
            case GLOBAL -> Text.translatable("skinforge.players.global", result.assignment().asset);
            case VANILLA -> Text.translatable("skinforge.players.vanilla");
        };
    }

    // ---- Preview ----

    private void drawPreview(DrawContext context) {
        int top = panelY + 20;
        context.fill(previewX, top, previewX + previewWidth, previewBottom, 0xFF0E1014);
        if (client.player == null || previewBottom - top < 30) {
            return;
        }
        int captionY = previewBottom - 11;
        Appearance appearance;
        AbstractClientPlayerEntity body = client.player;
        SkinTextures vanillaSkin = null;
        Text caption;
        if (tab == Tab.PLAYERS && importTarget() != null) {
            Target target = importTarget();
            appearance = PlayerAppearances.of(target.uuid(), target.name());
            caption = Text.literal(target.name());
            body = loadedPlayer(target.uuid());
            PlayerListEntry entry = client.getNetworkHandler() == null ? null : client.getNetworkHandler().getPlayerListEntry(target.uuid());
            if (body == null) {
                // Too far away to have an entity: show their look on our own pose.
                body = client.player;
                vanillaSkin = entry == null ? null : entry.getSkinTextures();
            }
        } else {
            Assignment display = mod.assignment(importTarget());
            String asset = tab == Tab.LIBRARY && selectedAsset != null ? selectedAsset : display == null ? null : display.asset;
            LoadedAsset loaded = asset == null ? null : mod.models().get(asset);
            appearance = loaded == null ? null : new Appearance(OverrideResolver.Source.PLAYER, display == null ? new Assignment(asset) : display, loaded);
            caption = asset == null ? Text.translatable("skinforge.players.vanilla") : Text.literal(asset);
        }
        preview.draw(context, previewX + 2, top + 2, previewX + previewWidth - 2, captionY - 2, body, appearance, vanillaSkin);
        Draw.centered(context, textRenderer, caption, previewX + previewWidth / 2, captionY, previewWidth - 8, Theme.MUTED);
    }

    private @Nullable AbstractClientPlayerEntity loadedPlayer(UUID uuid) {
        PlayerEntity player = client.world == null ? null : client.world.getPlayerByUuid(uuid);
        return player instanceof AbstractClientPlayerEntity loaded ? loaded : null;
    }

    // ---- Screen ----

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float deltaTicks) {
        super.renderBackground(context, mouseX, mouseY, deltaTicks);
        TextRenderer font = textRenderer;
        context.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, Theme.PANEL);
        context.drawStrokedRectangle(panelX, panelY, panelWidth, panelHeight, Theme.BORDER);
        context.drawText(font, title, panelX + 8, panelY + 7, Theme.TEXT, false);

        String scope = mod.config().scope() == null ? "" : mod.config().scope();
        int scopeX = panelX + 8 + font.getWidth(title) + 8;
        Text status = PlayerAppearances.isEnabled() ? Text.literal(scope)
            : Text.translatable("skinforge.paused", mod.panicKey().getBoundKeyLocalizedText());
        Draw.fitted(context, font, status, scopeX, panelY + 7, panelX + panelWidth - scopeX - 8,
            PlayerAppearances.isEnabled() ? Theme.MUTED : Theme.GOLD);
        drawPreview(context);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float deltaTicks) {
        boolean adjustable = mod.assignment(importTarget()) != null;
        sliders.forEach(slider -> slider.active = adjustable);
        super.render(context, mouseX, mouseY, deltaTicks);
    }

    @Override
    public void tick() {
        // Players join and leave, files arrive in the background.
        if (++ticks % 20 == 0 || seenLibraryVersion != mod.models().libraryVersion()) {
            rebuildRows();
        }
        if (client.player == null) {
            close();
        }
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (mod.panicKey().matchesKey(input)) {
            mod.togglePanic();
            return true;
        }
        if (mod.openKey().matchesKey(input) && !(getFocused() instanceof TextFieldWidget field && field.isActive())) {
            close();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public void removed() {
        mod.config().flush();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
