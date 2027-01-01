package dev.skinforge.gui;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/** Text that never runs out of its box. */
final class Draw {
    private Draw() {
    }

    static String fit(TextRenderer font, String text, int width) {
        if (font.getWidth(text) <= width) {
            return text;
        }
        return font.trimToWidth(text, Math.max(0, width - font.getWidth("…"))) + "…";
    }

    static void fitted(DrawContext context, TextRenderer font, Text text, int x, int y, int width, int color) {
        context.drawText(font, fit(font, text.getString(), width), x, y, color, false);
    }

    static void centered(DrawContext context, TextRenderer font, Text text, int centerX, int y, int width, int color) {
        String fitted = fit(font, text.getString(), width);
        context.drawText(font, fitted, centerX - font.getWidth(fitted) / 2, y, color, false);
    }
}
