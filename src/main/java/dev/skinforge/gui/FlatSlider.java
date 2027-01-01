package dev.skinforge.gui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;

/** A slim slider over a real value range. It reads the value every frame, so it always shows the config. */
final class FlatSlider extends SliderWidget {
    private final double min;
    private final double max;
    private final double step;
    private final DoubleSupplier getter;
    private final DoubleConsumer setter;
    private final DoubleFunction<Text> label;

    FlatSlider(int x, int y, int width, int height, double min, double max, double step,
               DoubleSupplier getter, DoubleConsumer setter, DoubleFunction<Text> label) {
        super(x, y, width, height, label.apply(getter.getAsDouble()), 0.0);
        this.min = min;
        this.max = max;
        this.step = step;
        this.getter = getter;
        this.setter = setter;
        this.label = label;
        sync();
    }

    private void sync() {
        value = Math.max(0.0, Math.min(1.0, (getter.getAsDouble() - min) / (max - min)));
        updateMessage();
    }

    @Override
    public void renderWidget(DrawContext context, int mouseX, int mouseY, float deltaTicks) {
        sync();
        context.fill(getX(), getY(), getRight(), getBottom(), isHovered() && active ? Theme.SURFACE_HOVER : Theme.SURFACE);
        int handle = getX() + (int) (value * (width - 3));
        context.fill(getX(), getBottom() - 2, getRight(), getBottom(), Theme.BORDER);
        if (active) {
            context.fill(getX(), getBottom() - 2, handle, getBottom(), Theme.ACCENT);
            context.fill(handle, getY() + 1, handle + 3, getBottom(), Theme.TEXT);
        }
        Draw.centered(context, MinecraftClient.getInstance().textRenderer, label.apply(getter.getAsDouble()),
            getX() + width / 2, getY() + (height - 9) / 2, width - 6, active ? Theme.TEXT : Theme.DISABLED);
        if (isFocused()) {
            context.drawStrokedRectangle(getX(), getY(), width, height, Theme.ACCENT);
        }
        setCursor(context);
    }

    @Override
    protected void updateMessage() {
        setMessage(label.apply(getter.getAsDouble()));
    }

    @Override
    protected void applyValue() {
        setter.accept(Math.round((min + value * (max - min)) / step) * step);
    }
}
