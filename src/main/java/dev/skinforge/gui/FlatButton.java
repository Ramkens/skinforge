package dev.skinforge.gui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

import java.util.function.BooleanSupplier;

/** A flat button. With a state supplier it becomes a tab or an on/off switch. */
final class FlatButton extends ClickableWidget {
    enum Style {
        BUTTON, TAB, SWITCH
    }

    private final Style style;
    private final BooleanSupplier state;
    private final Runnable action;

    FlatButton(int x, int y, int width, int height, Text message, Style style, BooleanSupplier state, Runnable action) {
        super(x, y, width, height, message);
        this.style = style;
        this.state = state;
        this.action = action;
    }

    static FlatButton button(int x, int y, int width, int height, Text message, Runnable action) {
        return new FlatButton(x, y, width, height, message, Style.BUTTON, () -> false, action);
    }

    @Override
    protected void renderWidget(DrawContext context, int mouseX, int mouseY, float deltaTicks) {
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        boolean on = state.getAsBoolean();
        int background = isSelected() && active ? Theme.SURFACE_HOVER : Theme.SURFACE;
        context.fill(getX(), getY(), getRight(), getBottom(), background);
        int textColor = active ? Theme.TEXT : Theme.DISABLED;
        int textY = getY() + (height - 8) / 2;

        if (style == Style.SWITCH) {
            int boxY = getY() + (height - 8) / 2;
            context.fill(getX() + 5, boxY, getX() + 21, boxY + 8, on && active ? Theme.ACCENT : Theme.BORDER);
            int knob = on ? getX() + 14 : getX() + 6;
            context.fill(knob, boxY + 1, knob + 6, boxY + 7, active ? Theme.TEXT : Theme.DISABLED);
            Draw.fitted(context, font, getMessage(), getX() + 26, textY, width - 30, textColor);
        } else {
            if (style == Style.TAB && on) {
                context.fill(getX(), getBottom() - 2, getRight(), getBottom(), Theme.ACCENT);
            } else if (style == Style.TAB) {
                textColor = Theme.MUTED;
            }
            Draw.centered(context, font, getMessage(), getX() + width / 2, textY, width - 6, textColor);
        }
        if (isFocused()) {
            context.drawStrokedRectangle(getX(), getY(), width, height, Theme.ACCENT);
        }
        setCursor(context);
    }

    @Override
    public void onClick(Click click, boolean doubled) {
        action.run();
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (isInteractable() && input.isEnterOrSpace()) {
            playDownSound(MinecraftClient.getInstance().getSoundManager());
            action.run();
            return true;
        }
        return false;
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) {
        appendDefaultNarrations(builder);
    }
}
