package com.jahvon.aimlock;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/**
 * Opened from Mod Menu. Two columns:
 * left = aim assist (strength, flick-away, on/off), right = radar (on/off, show time, size, range, arrow).
 */
public class AimLockConfigScreen extends Screen {
    private static final int COLUMN_WIDTH = 150;
    private static final int ROW_HEIGHT = 24;

    private final Screen parent;

    public AimLockConfigScreen(Screen parent) {
        super(Component.translatable("screen.aimlock.title"));
        this.parent = parent;
    }

    private int top() {
        return this.height / 6;
    }

    private int rowY(int row) {
        return top() + 10 + row * ROW_HEIGHT;
    }

    @Override
    protected void init() {
        int leftX = this.width / 2 - COLUMN_WIDTH - 5;
        int rightX = this.width / 2 + 5;
        AimLockConfig config = AimLockConfig.get();

        // ---- Left column: aim assist ----
        this.addRenderableWidget(new IntSlider(leftX, rowY(0), COLUMN_WIDTH, 20,
                1, 100, config.strength,
                "screen.aimlock.strength",
                value -> value >= 100 ? "Full" : value + "%",
                value -> AimLockConfig.get().strength = value));

        this.addRenderableWidget(new IntSlider(leftX, rowY(1), COLUMN_WIDTH, 20,
                10, 120, config.breakAwayDegrees,
                "screen.aimlock.breakaway",
                value -> value + "°",
                value -> AimLockConfig.get().breakAwayDegrees = value));

        this.addRenderableWidget(Button.builder(aimLabel(), button -> {
            AimLockConfig c = AimLockConfig.get();
            c.enabled = !c.enabled;
            button.setMessage(aimLabel());
        }).bounds(leftX, rowY(2), COLUMN_WIDTH, 20).build());

        // ---- Right column: radar ----
        this.addRenderableWidget(Button.builder(radarLabel(), button -> {
            AimLockConfig c = AimLockConfig.get();
            c.radarEnabled = !c.radarEnabled;
            button.setMessage(radarLabel());
        }).bounds(rightX, rowY(0), COLUMN_WIDTH, 20).build());

        this.addRenderableWidget(new IntSlider(rightX, rowY(1), COLUMN_WIDTH, 20,
                0, 60, config.radarSeconds,
                "screen.aimlock.radar_seconds",
                value -> value == 0 ? "Until toggled" : value + "s",
                value -> AimLockConfig.get().radarSeconds = value));

        this.addRenderableWidget(new IntSlider(rightX, rowY(2), COLUMN_WIDTH, 20,
                70, 200, config.radarSize,
                "screen.aimlock.radar_size",
                value -> value + "px",
                value -> AimLockConfig.get().radarSize = value));

        this.addRenderableWidget(new IntSlider(rightX, rowY(3), COLUMN_WIDTH, 20,
                16, 128, config.radarRange,
                "screen.aimlock.radar_range",
                value -> value + " blocks",
                value -> AimLockConfig.get().radarRange = value));

        this.addRenderableWidget(new IntSlider(rightX, rowY(4), COLUMN_WIDTH, 20,
                30, 150, config.arrowSize,
                "screen.aimlock.arrow_size",
                value -> value + "px",
                value -> AimLockConfig.get().arrowSize = value));

        this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
                .bounds(this.width / 2 - 100, rowY(5) + 8, 200, 20).build());
    }

    /** There is no label widget, so headings and hints are drawn by hand. */
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractRenderState(graphics, mouseX, mouseY, delta);

        int centerX = this.width / 2;
        int leftX = centerX - COLUMN_WIDTH - 5;
        int rightX = centerX + 5;

        centered(graphics, this.title.getString(), centerX, top() - 20, 0xFFFFFFFF);
        centered(graphics, Component.translatable("screen.aimlock.col_aim").getString(),
                leftX + COLUMN_WIDTH / 2, top() - 4, 0xFFFFE060);
        centered(graphics, Component.translatable("screen.aimlock.col_radar").getString(),
                rightX + COLUMN_WIDTH / 2, top() - 4, 0xFFFF5555);

        int hintY = rowY(5) + 36;
        centered(graphics, Component.translatable("screen.aimlock.hint").getString(),
                centerX, hintY, 0xFFAAAAAA);
        centered(graphics, Component.translatable("screen.aimlock.hint2").getString(),
                centerX, hintY + 12, 0xFFAAAAAA);
    }

    private void centered(GuiGraphicsExtractor graphics, String text, int x, int y, int color) {
        graphics.text(this.font, text, x - this.font.width(text) / 2, y, color, true);
    }

    private static Component aimLabel() {
        return Component.translatable(AimLockConfig.get().enabled
                ? "screen.aimlock.enabled_on"
                : "screen.aimlock.enabled_off");
    }

    private static Component radarLabel() {
        return Component.translatable(AimLockConfig.get().radarEnabled
                ? "screen.aimlock.radar_on"
                : "screen.aimlock.radar_off");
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
                return; // called by the parent constructor before our fields are set
            }
            setMessage(Component.translatable(labelKey, formatter.apply(current())));
        }

        @Override
        protected void applyValue() {
            onChange.accept(current());
        }
    }
}
