package dev.skinforge.gui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.gui.cursor.StandardCursors;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.text.Text;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** A scrolling list. Each row has a title, a subtitle and its own small buttons on the right. */
final class FlatList extends ClickableWidget {
    static final int ROW_HEIGHT = 24;
    private static final int SCROLLBAR = 3;
    private static final int ACTION_HEIGHT = 16;

    record Action(Text label, int color, Runnable run) {
        int width(TextRenderer font) {
            return font.getWidth(label) + 8;
        }
    }

    record Row(Text title, Text subtitle, boolean selected, @Nullable SkinTextures head, Runnable select, List<Action> actions) {
    }

    private List<Row> rows = List.of();
    private Text emptyText = Text.empty();
    private double scroll;
    private boolean draggingBar;

    FlatList(int x, int y, int width, int height, Text message) {
        super(x, y, width, height, message);
    }

    void setRows(List<Row> rows, Text emptyText) {
        this.rows = rows;
        this.emptyText = emptyText;
        setScroll(scroll);
    }

    double scroll() {
        return scroll;
    }

    void setScroll(double value) {
        scroll = Math.max(0.0, Math.min(maxScroll(), value));
    }

    private int maxScroll() {
        return Math.max(0, rows.size() * ROW_HEIGHT - height);
    }

    private int rowRight() {
        return getRight() - (maxScroll() > 0 ? SCROLLBAR + 2 : 0);
    }

    @Override
    protected void renderWidget(DrawContext context, int mouseX, int mouseY, float deltaTicks) {
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        context.fill(getX(), getY(), getRight(), getBottom(), 0xFF0E1014);
        if (rows.isEmpty()) {
            int y = getY() + Math.max(4, height / 2 - 10);
            for (var line : font.wrapLines(emptyText, width - 16)) {
                context.drawText(font, line, getX() + (width - font.getWidth(line)) / 2, y, Theme.MUTED, false);
                y += 10;
            }
            return;
        }

        context.enableScissor(getX(), getY(), getRight(), getBottom());
        int right = rowRight();
        int first = (int) (scroll / ROW_HEIGHT);
        int last = Math.min(rows.size(), first + height / ROW_HEIGHT + 2);
        for (int i = first; i < last; i++) {
            Row row = rows.get(i);
            int top = rowTop(i);
            boolean hovered = isHovered() && mouseX < right && mouseY >= top && mouseY < top + ROW_HEIGHT;
            if (row.selected() || hovered) {
                context.fill(getX(), top, right, top + ROW_HEIGHT - 1, row.selected() ? Theme.ACCENT_DARK : Theme.SURFACE);
            }
            int textX = getX() + 6;
            if (row.head() != null) {
                PlayerSkinDrawer.draw(context, row.head(), textX, top + 4, 15);
                textX += 20;
            }
            int actionX = right - 4;
            for (int a = row.actions().size() - 1; a >= 0; a--) {
                Action action = row.actions().get(a);
                int actionWidth = action.width(font);
                actionX -= actionWidth;
                boolean over = hovered && inAction(mouseX, mouseY, actionX, actionWidth, top);
                context.fill(actionX, top + 3, actionX + actionWidth, top + 3 + ACTION_HEIGHT, over ? Theme.ACCENT : Theme.BORDER);
                context.drawText(font, action.label(), actionX + 4, top + 7, over ? Theme.TEXT : action.color(), false);
                actionX -= 3;
            }
            int textWidth = actionX - textX - 2;
            Draw.fitted(context, font, row.title(), textX, top + 3, textWidth, Theme.TEXT);
            Draw.fitted(context, font, row.subtitle(), textX, top + 13, textWidth, Theme.MUTED);
            if (hovered) {
                context.setCursor(StandardCursors.POINTING_HAND);
            }
        }
        context.disableScissor();

        if (maxScroll() > 0) {
            int barHeight = barHeight();
            int barY = getY() + (int) (scroll / maxScroll() * (height - barHeight));
            context.fill(getRight() - SCROLLBAR, barY, getRight(), barY + barHeight, draggingBar ? Theme.ACCENT : Theme.DISABLED);
        }
    }

    private int barHeight() {
        return Math.max(12, height * height / (rows.size() * ROW_HEIGHT));
    }

    private int rowTop(int index) {
        return getY() + index * ROW_HEIGHT - (int) scroll;
    }

    private static boolean inAction(double mouseX, double mouseY, int x, int width, int rowTop) {
        return mouseX >= x && mouseX < x + width && mouseY >= rowTop + 3 && mouseY < rowTop + 3 + ACTION_HEIGHT;
    }

    @Override
    public void onClick(Click click, boolean doubled) {
        if (maxScroll() > 0 && click.x() >= rowRight()) {
            draggingBar = true;
            return;
        }
        int index = (int) ((click.y() - getY() + (int) scroll) / ROW_HEIGHT);
        if (index < 0 || index >= rows.size()) {
            return;
        }
        Row row = rows.get(index);
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        int actionX = rowRight() - 4;
        for (int a = row.actions().size() - 1; a >= 0; a--) {
            Action action = row.actions().get(a);
            actionX -= action.width(font);
            if (inAction(click.x(), click.y(), actionX, action.width(font), rowTop(index))) {
                action.run().run();
                return;
            }
            actionX -= 3;
        }
        row.select().run();
    }

    @Override
    protected void onDrag(Click click, double offsetX, double offsetY) {
        if (draggingBar) {
            setScroll(scroll + offsetY * maxScroll() / Math.max(1, height - barHeight()));
        }
    }

    @Override
    public void onRelease(Click click) {
        draggingBar = false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (maxScroll() == 0) {
            return false;
        }
        setScroll(scroll - verticalAmount * ROW_HEIGHT);
        return true;
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {
        appendDefaultNarrations(builder);
    }
}
