package com.jahvon.aimlock;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/** Opened from Mod Menu. Strength slider, flick-away slider, on/off button, Done. */
public class AimLockConfigScreen extends Screen {
    private final Screen parent;

    public AimLockConfigScreen(Screen parent) {
        super(Component.translatable("screen.aimlock.title"));
        this.parent = parent;
    }

    private int top() {
        return this.height / 4;
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int top = top();
        AimLockConfig config = AimLockConfig.get();

        // Aim assist strength: 1 (mild) to 100 (full lock-on).
        this.addRenderableWidget(new IntSlider(centerX - 100, top + 10, 200, 20,
                1, 100, config.strength,
                "screen.aimlock.strength",
                value -> value >= 100 ? "Full lock-on" : value + "%",
                value -> AimLockConfig.get().strength = value));

        // Flick-away release: lower = easier to break free.
        this.addRenderableWidget(new IntSlider(centerX - 100, top + 36, 200, 20,
                10, 120, config.breakAwayDegrees,
                "screen.aimlock.breakaway",
                value -> value + "°",
                value -> AimLockConfig.get().breakAwayDegrees = value));

        this.addRenderableWidget(Button.builder(enabledLabel(), button -> {
            AimLockConfig c = AimLockConfig.get();
            c.enabled = !c.enabled;
            button.setMessage(enabledLabel());
        }).bounds(centerX - 100, top + 62, 200, 20).build());

        this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
                .bounds(centerX - 100, top + 116, 200, 20).build());
    }

    /** There is no label widget, so the heading and hints are drawn by hand. */
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractRenderState(graphics, mouseX, mouseY, delta);

        int centerX = this.width / 2;
        int top = top();

        String heading = this.title.getString();
        graphics.text(this.font, heading,
                centerX - this.font.width(heading) / 2, top - 16, 0xFFFFFFFF, true);

        String hint1 = Component.translatable("screen.aimlock.hint").getString();
        graphics.text(this.font, hint1,
                centerX - this.font.width(hint1) / 2, top + 90, 0xFFAAAAAA, true);

        String hint2 = Component.translatable("screen.aimlock.hint2").getString();
        graphics.text(this.font, hint2,
                centerX - this.font.width(hint2) / 2, top + 102, 0xFFAAAAAA, true);
    }

    private static Component enabledLabel() {
        return Component.translatable(AimLockConfig.get().enabled
                ? "screen.aimlock.enabled_on"
                : "screen.aimlock.enabled_off");
    }

    @Override
    public void onClose() {
        AimLockConfig.save();
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.parent);
        }
    }

    /** A whole-number slider between min and max. */
    private static final class IntSlider extends AbstractSliderButton {
        private final int min;
        private final int max;
        private final String labelKey;
        private final IntFunction<String> formatter;
        private final IntConsumer onChange;

        IntSlider(int x, int y, int width, int height, int min, int max, int initial,
                  String labelKey, IntFunction<String> formatter, IntConsumer onChange) {
            super(x, y, width, height, Component.empty(), (initial - min) / (double) (max - min));
            this.min = min;
            this.max = max;
            this.labelKey = labelKey;
            this.formatter = formatter;
            this.onChange = onChange;
            updateMessage();
        }

        private int current() {
            return min + (int) Math.round(this.value * (max - min));
        }

        @Override
        protected void updateMessage() {
            if (this.labelKey == null) {
                return; // called before our fields were set
            }
            setMessage(Component.translatable(labelKey, formatter.apply(current())));
        }

        @Override
        protected void applyValue() {
            onChange.accept(current());
        }
    }
}
