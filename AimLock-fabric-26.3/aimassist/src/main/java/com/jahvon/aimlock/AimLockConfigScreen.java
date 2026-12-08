package com.jahvon.aimlock;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/**
 * Opened from Mod Menu. Three columns:
 * left = aim assist, middle = radar, right = auto water.
 */
public class AimLockConfigScreen extends Screen {
    private static final int COLUMN_WIDTH = 120;
    private static final int GAP = 5;
    private static final int ROW_HEIGHT = 24;

    private final Screen parent;

    public AimLockConfigScreen(Screen parent) {
        super(Component.translatable("screen.aimlock.title"));
        this.parent = parent;
    }

    private int top() {
        return this.height / 8;
    }

    private int rowY(int row) {
        return top() + 10 + row * ROW_HEIGHT;
    }

    private int columnX(int column) {
        int totalWidth = COLUMN_WIDTH * 3 + GAP * 2;
        return this.width / 2 - totalWidth / 2 + column * (COLUMN_WIDTH + GAP);
    }

    @Override
    protected void init() {
        AimLockConfig config = AimLockConfig.get();

        // ---- Column 0: aim assist ----
        int x = columnX(0);
        this.addRenderableWidget(new IntSlider(x, rowY(0), COLUMN_WIDTH, 20,
                1, 100, config.strength,
                "screen.aimlock.strength",
                value -> value >= 100 ? "Full" : value + "%",
                value -> AimLockConfig.get().strength = value));

        this.addRenderableWidget(new IntSlider(x, rowY(1), COLUMN_WIDTH, 20,
                10, 120, config.breakAwayDegrees,
                "screen.aimlock.breakaway",
                value -> value + "°",
                value -> AimLockConfig.get().breakAwayDegrees = value));

        addToggle(x, rowY(2), "screen.aimlock.enabled_on", "screen.aimlock.enabled_off",
                () -> AimLockConfig.get().enabled,
                () -> AimLockConfig.get().enabled = !AimLockConfig.get().enabled);

        // Ore tracer lives under the aim assist rows in this column.
        addToggle(x, rowY(3), "screen.aimlock.ore_on", "screen.aimlock.ore_off",
                () -> AimLockConfig.get().oreEnabled,
                () -> AimLockConfig.get().oreEnabled = !AimLockConfig.get().oreEnabled);

        this.addRenderableWidget(Button.builder(
                Component.translatable("screen.aimlock.ore_type", OreTracer.typeName(config.oreType)),
                button -> {
                    AimLockConfig c = AimLockConfig.get();
                    c.oreType = (c.oreType + 1) % OreTracer.TYPE_COUNT;
                    OreTracer.onTypeChanged();
                    button.setMessage(Component.translatable("screen.aimlock.ore_type", OreTracer.typeName(c.oreType)));
                }).bounds(x, rowY(4), COLUMN_WIDTH, 20).build());

        this.addRenderableWidget(new IntSlider(x, rowY(5), COLUMN_WIDTH, 20,
                2, 8, config.oreRangeChunks,
                "screen.aimlock.ore_range",
                value -> value + " chunks",
                value -> AimLockConfig.get().oreRangeChunks = value));

        // ---- Column 1: radar ----
        x = columnX(1);
        addToggle(x, rowY(0), "screen.aimlock.radar_on", "screen.aimlock.radar_off",
                () -> AimLockConfig.get().radarEnabled,
                () -> AimLockConfig.get().radarEnabled = !AimLockConfig.get().radarEnabled);

        this.addRenderableWidget(new IntSlider(x, rowY(1), COLUMN_WIDTH, 20,
                0, 60, config.radarSeconds,
                "screen.aimlock.radar_seconds",
                value -> value == 0 ? "Hold" : value + "s",
                value -> AimLockConfig.get().radarSeconds = value));

        this.addRenderableWidget(new IntSlider(x, rowY(2), COLUMN_WIDTH, 20,
                70, 200, config.radarSize,
                "screen.aimlock.radar_size",
                value -> value + "px",
                value -> AimLockConfig.get().radarSize = value));

        this.addRenderableWidget(new IntSlider(x, rowY(3), COLUMN_WIDTH, 20,
                16, 128, config.radarRange,
                "screen.aimlock.radar_range",
                value -> value + "m",
                value -> AimLockConfig.get().radarRange = value));

        this.addRenderableWidget(new IntSlider(x, rowY(4), COLUMN_WIDTH, 20,
                30, 150, config.arrowSize,
                "screen.aimlock.arrow_size",
                value -> value + "px",
                value -> AimLockConfig.get().arrowSize = value));

        // ---- Column 2: auto water ----
        x = columnX(2);
        addToggle(x, rowY(0), "screen.aimlock.water_on", "screen.aimlock.water_off",
                () -> AimLockConfig.get().waterEnabled,
                () -> AimLockConfig.get().waterEnabled = !AimLockConfig.get().waterEnabled);

        addToggle(x, rowY(1), "screen.aimlock.water_webs_on", "screen.aimlock.water_webs_off",
                () -> AimLockConfig.get().waterWebs,
                () -> AimLockConfig.get().waterWebs = !AimLockConfig.get().waterWebs);

        addToggle(x, rowY(2), "screen.aimlock.water_fire_on", "screen.aimlock.water_fire_off",
                () -> AimLockConfig.get().waterFire,
                () -> AimLockConfig.get().waterFire = !AimLockConfig.get().waterFire);

        // Reaction time: 0 = instant, otherwise shown in milliseconds (1 tick = 50 ms).
        this.addRenderableWidget(new IntSlider(x, rowY(3), COLUMN_WIDTH, 20,
                0, 20, config.waterDelayTicks,
                "screen.aimlock.water_delay",
                value -> value == 0 ? "Instant" : (value * 50) + "ms",
                value -> AimLockConfig.get().waterDelayTicks = value));

        // How fast the view turns while it pours / picks up: 100 = instant, low = slow and smooth.
        this.addRenderableWidget(new IntSlider(x, rowY(4), COLUMN_WIDTH, 20,
                10, 100, config.waterTurnSpeed,
                "screen.aimlock.water_turn",
                value -> value >= 100 ? "Instant" : value + "%",
                value -> AimLockConfig.get().waterTurnSpeed = value));

        addToggle(x, rowY(5), "screen.aimlock.water_pickup_on", "screen.aimlock.water_pickup_off",
                () -> AimLockConfig.get().waterPickup,
                () -> AimLockConfig.get().waterPickup = !AimLockConfig.get().waterPickup);

        this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
                .bounds(this.width / 2 - 100, rowY(6) + 2, 200, 20).build());
    }

    /** A button that flips a setting and shows "on" or "off" text. */
    private void addToggle(int x, int y, String onKey, String offKey,
                           BooleanSupplier current, Runnable flip) {
        this.addRenderableWidget(Button.builder(
                Component.translatable(current.getAsBoolean() ? onKey : offKey),
                button -> {
                    flip.run();
                    button.setMessage(Component.translatable(current.getAsBoolean() ? onKey : offKey));
                }).bounds(x, y, COLUMN_WIDTH, 20).build());
    }

    /** There is no label widget, so headings and hints are drawn by hand. */
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractRenderState(graphics, mouseX, mouseY, delta);

        centered(graphics, this.title.getString(), this.width / 2, top() - 20, 0xFFFFFFFF);
        centered(graphics, Component.translatable("screen.aimlock.col_aim").getString(),
                columnX(0) + COLUMN_WIDTH / 2, top() - 4, 0xFFFFE060);
        centered(graphics, Component.translatable("screen.aimlock.col_radar").getString(),
                columnX(1) + COLUMN_WIDTH / 2, top() - 4, 0xFFFF5555);
        centered(graphics, Component.translatable("screen.aimlock.col_water").getString(),
                columnX(2) + COLUMN_WIDTH / 2, top() - 4, 0xFF55AAFF);

        int hintY = rowY(6) + 30;
        centered(graphics, Component.translatable("screen.aimlock.hint").getString(),
                this.width / 2, hintY, 0xFFAAAAAA);
        centered(graphics, Component.translatable("screen.aimlock.hint2").getString(),
                this.width / 2, hintY + 12, 0xFFAAAAAA);
    }

    private void centered(GuiGraphicsExtractor graphics, String text, int x, int y, int color) {
        graphics.text(this.font, text, x - this.font.width(text) / 2, y, color, true);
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
