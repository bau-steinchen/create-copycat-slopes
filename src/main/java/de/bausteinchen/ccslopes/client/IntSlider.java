package de.bausteinchen.ccslopes.client;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;

import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** Integer slider with a step size; holding shift uses steps of 1. */
public class IntSlider extends AbstractSliderButton {
    private final int min, max, step;
    private final IntFunction<Component> label;
    private final IntConsumer onChange;
    private int intValue;

    public IntSlider(int x, int y, int width, int height, int min, int max, int step, int value,
                     IntFunction<Component> label, IntConsumer onChange) {
        super(x, y, width, height, Component.empty(), 0);
        this.min = min;
        this.max = Math.max(min + 1, max);
        this.step = Math.max(1, step);
        this.label = label;
        this.onChange = onChange;
        set(value);
    }

    public int get() {
        return intValue;
    }

    public void set(int v) {
        intValue = Mth.clamp(v, min, max);
        value = (intValue - min) / (double) (max - min);
        updateMessage();
    }

    @Override
    protected void updateMessage() {
        setMessage(label.apply(intValue));
    }

    @Override
    protected void applyValue() {
        int s = Screen.hasShiftDown() ? 1 : step;
        int v = min + (int) Math.round(value * (max - min) / s) * s;
        v = Mth.clamp(v, min, max);
        if (v != intValue) {
            intValue = v;
            onChange.accept(v);
        }
        updateMessage();
    }
}
