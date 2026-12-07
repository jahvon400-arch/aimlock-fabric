package com.jahvon.aimlock;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** Opened from Mod Menu. Strength slider, on/off button, Done. */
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

        this.addRenderableWidget(new StrengthSlider(centerX - 100, top + 10, 200, 20));

        this.addRenderableWidget(Button.builder(enabledLabel(), button -> {
            AimLockConfig config = AimLockConfig.get();
            config.enabled = !config.enabled;
            button.setMessage(enabledLabel());
        }).bounds(centerX - 100, top + 36, 200, 20).build());

        this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
                .bounds(centerX - 100, top + 96, 200, 20).build());
    }

    /** There is no label widget, so the heading and hint are drawn by hand. */
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractRenderState(graphics, mouseX, mouseY, delta);

        int centerX = this.width / 2;
        int top = top();

        String heading = this.title.getString();
        graphics.text(this.font, heading,
                centerX - this.font.width(heading) / 2, top - 16, 0xFFFFFFFF, true);

        String hint = Component.translatable("screen.aimlock.hint").getString();
        graphics.text(this.font, hint,
                centerX - this.font.width(hint) / 2, top + 66, 0xFFAAAAAA, true);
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

    /** Slider from 1 (mild) to 100 (full lock-on). */
    private static final class StrengthSlider extends AbstractSliderButton {
        StrengthSlider(int x, int y, int width, int height) {
            super(x, y, width, height, Component.empty(), (AimLockConfig.get().strength - 1) / 99.0);
            updateMessage();
        }

        private int strengthValue() {
            return 1 + (int) Math.round(this.value * 99.0);
        }

        @Override
        protected void updateMessage() {
            int strength = strengthValue();
            String label = strength >= 100 ? "Full lock-on" : strength + "%";
            setMessage(Component.translatable("screen.aimlock.strength", label));
        }

        @Override
        protected void applyValue() {
            AimLockConfig.get().strength = strengthValue();
        }
    }
}
