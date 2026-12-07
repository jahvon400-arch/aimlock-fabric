package com.jahvon.aimlock;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;

/**
 * Player radar.
 *
 * - Press U to show the radar for the number of seconds set in Mod Menu (press U again to hide it early).
 *   If the show time is set to 0, the radar stays up until you press U again.
 * - The radar is a top-right square: you are in the middle, the top is the way you are facing,
 *   and every other player is a dot. The nearest player is a bigger red dot.
 * - A big red arrow around your crosshair points toward the nearest player, with their name and distance.
 * - Press O (rebindable) to turn the whole radar feature on or off.
 */
public final class RadarHud {
    private static KeyMapping showKey;
    private static KeyMapping enableKey;

    /** Wall-clock time (ms) when the radar hides itself again. */
    private static long visibleUntil = 0L;
    /** True when the show time is 0 (stay up until toggled). */
    private static boolean sticky = false;

    private RadarHud() {
    }

    public static void init() {
        showKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key." + AimLockClient.MOD_ID + ".radar_show",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_U,
                AimLockClient.CATEGORY));

        enableKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key." + AimLockClient.MOD_ID + ".radar_enable",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_O,
                AimLockClient.CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(RadarHud::onTick);

        HudElementRegistry.attachElementBefore(
                VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(AimLockClient.MOD_ID, "radar"),
                RadarHud::extract);
    }

    private static boolean isVisible() {
        AimLockConfig config = AimLockConfig.get();
        if (!config.radarEnabled) {
            return false;
        }
        return sticky || System.currentTimeMillis() < visibleUntil;
    }

    private static void onTick(Minecraft client) {
        while (enableKey.consumeClick()) {
            AimLockConfig config = AimLockConfig.get();
            config.radarEnabled = !config.radarEnabled;
            sticky = false;
            visibleUntil = 0L;
            AimLockConfig.save();
            if (client.player != null) {
                client.player.sendSystemMessage(Component.translatable(config.radarEnabled
                        ? "message.aimlock.radar_enabled"
                        : "message.aimlock.radar_disabled"));
            }
        }

        while (showKey.consumeClick()) {
            AimLockConfig config = AimLockConfig.get();
            if (!config.radarEnabled) {
                if (client.player != null) {
                    client.player.sendSystemMessage(Component.translatable("message.aimlock.radar_off_hint"));
                }
                continue;
            }
            if (isVisible()) {
                sticky = false;
                visibleUntil = 0L; // press again to hide early
            } else if (config.radarSeconds <= 0) {
                sticky = true;
            } else {
                visibleUntil = System.currentTimeMillis() + config.radarSeconds * 1000L;
            }
        }
    }

    // ---------------------------------------------------------------- drawing

    private static void extract(GuiGraphicsExtractor graphics, DeltaTracker tickCounter) {
        if (!isVisible()) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        LocalPlayer self = client.player;
        if (self == null || client.level == null) {
            return;
        }

        AimLockConfig config = AimLockConfig.get();

        double yaw = Math.toRadians(self.getYRot());
        double sin = Math.sin(yaw);
        double cos = Math.cos(yaw);

        // Find the nearest other player.
        Player nearest = null;
        double nearestDistSq = Double.MAX_VALUE;
        for (Player other : client.level.players()) {
            if (other == self || other.isSpectator() || !other.isAlive()) {
                continue;
            }
            double dx = other.getX() - self.getX();
            double dz = other.getZ() - self.getZ();
            double distSq = dx * dx + dz * dz;
            if (distSq < nearestDistSq) {
                nearestDistSq = distSq;
                nearest = other;
            }
        }

        drawRadar(graphics, client, self, nearest, sin, cos, config);
        if (nearest != null) {
            drawArrow(graphics, client, self, nearest, sin, cos, config);
        }
    }

    private static void drawRadar(GuiGraphicsExtractor g, Minecraft client, LocalPlayer self,
                                  Player nearest, double sin, double cos, AimLockConfig config) {
        int size = config.radarSize;
        int x0 = client.getWindow().getGuiScaledWidth() - size - 10;
        int y0 = 10;
        int cx = x0 + size / 2;
        int cy = y0 + size / 2;

        // Background, border, and crosshair lines.
        g.fill(x0 - 1, y0 - 1, x0 + size + 1, y0 + size + 1, 0xFFFFFFFF);
        g.fill(x0, y0, x0 + size, y0 + size, 0xCC101418);
        g.fill(x0, cy, x0 + size, cy + 1, 0x44FFFFFF);
        g.fill(cx, y0, cx + 1, y0 + size, 0x44FFFFFF);

        double maxRadius = size / 2.0 - 4.0;
        double scale = maxRadius / config.radarRange;

        for (Player other : client.level.players()) {
            if (other == self || other.isSpectator() || !other.isAlive()) {
                continue;
            }
            double dx = other.getX() - self.getX();
            double dz = other.getZ() - self.getZ();

            // Up on the radar is the way you are facing.
            double forward = dx * -sin + dz * cos;
            double right = dx * -cos + dz * -sin;

            double px = right * scale;
            double py = -forward * scale;

            // Players beyond the range are pinned to the edge so you still see the direction.
            double len = Math.hypot(px, py);
            if (len > maxRadius) {
                px = px / len * maxRadius;
                py = py / len * maxRadius;
            }

            int sx = cx + (int) Math.round(px);
            int sy = cy + (int) Math.round(py);

            if (other == nearest) {
                g.fill(sx - 4, sy - 4, sx + 4, sy + 4, 0xFF000000);
                g.fill(sx - 3, sy - 3, sx + 3, sy + 3, 0xFFFF2020);
            } else {
                g.fill(sx - 3, sy - 3, sx + 3, sy + 3, 0xFF000000);
                g.fill(sx - 2, sy - 2, sx + 2, sy + 2, 0xFFFFE060);
            }
        }

        // You, in the middle.
        g.fill(cx - 3, cy - 3, cx + 3, cy + 3, 0xFF000000);
        g.fill(cx - 2, cy - 2, cx + 2, cy + 2, 0xFF50FF70);

        String footer = nearest == null
                ? Component.translatable("radar.aimlock.none").getString()
                : config.radarRange + "m";
        g.text(client.font, footer, x0 + 3, y0 + size - 11, 0xFFAAAAAA, true);
    }

    private static void drawArrow(GuiGraphicsExtractor g, Minecraft client, LocalPlayer self,
                                  Player nearest, double sin, double cos, AimLockConfig config) {
        double dx = nearest.getX() - self.getX();
        double dz = nearest.getZ() - self.getZ();
        double forward = dx * -sin + dz * cos;
        double right = dx * -cos + dz * -sin;

        // Angle from straight ahead: 0 = in front, positive = to your right.
        double angle = Math.atan2(right, forward);
        double dirX = Math.sin(angle);
        double dirY = -Math.cos(angle);

        int centerX = client.getWindow().getGuiScaledWidth() / 2;
        int centerY = client.getWindow().getGuiScaledHeight() / 2;

        double size = config.arrowSize;
        double inner = 22.0; // keeps the crosshair clear
        double startX = centerX + dirX * inner;
        double startY = centerY + dirY * inner;
        double tipX = centerX + dirX * (inner + size);
        double tipY = centerY + dirY * (inner + size);

        int thick = Math.max(5, (int) (size / 9));
        double headLen = size * 0.42;
        double wing = Math.toRadians(28);

        // Direction pointing back from the tip, rotated +/- wing for the two head strokes.
        double backX = -dirX;
        double backY = -dirY;
        double leftX = tipX + (backX * Math.cos(wing) - backY * Math.sin(wing)) * headLen;
        double leftY = tipY + (backX * Math.sin(wing) + backY * Math.cos(wing)) * headLen;
        double rightX = tipX + (backX * Math.cos(-wing) - backY * Math.sin(-wing)) * headLen;
        double rightY = tipY + (backX * Math.sin(-wing) + backY * Math.cos(-wing)) * headLen;

        // Black outline pass, then red on top.
        int outline = 0xFF000000;
        int red = 0xFFFF2020;
        thickLine(g, startX, startY, tipX, tipY, thick + 4, outline);
        thickLine(g, tipX, tipY, leftX, leftY, thick + 4, outline);
        thickLine(g, tipX, tipY, rightX, rightY, thick + 4, outline);
        thickLine(g, startX, startY, tipX, tipY, thick, red);
        thickLine(g, tipX, tipY, leftX, leftY, thick, red);
        thickLine(g, tipX, tipY, rightX, rightY, thick, red);

        // Name and distance next to the tip.
        int distance = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
        String label = nearest.getName().getString() + "  " + distance + "m";
        int textX = (int) Math.round(tipX) - client.font.width(label) / 2;
        int textY = (int) Math.round(tipY) + (dirY >= 0 ? thick + 10 : -(thick + 18));
        g.text(client.font, label, textX, textY, 0xFFFF5555, true);
    }

    /** Draws a thick line out of small squares, so no rotation or matrix API is needed. */
    private static void thickLine(GuiGraphicsExtractor g, double x0, double y0, double x1, double y1,
                                  int thickness, int color) {
        double length = Math.hypot(x1 - x0, y1 - y0);
        int steps = Math.max(1, (int) Math.ceil(length));
        int half = thickness / 2;
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            int x = (int) Math.round(x0 + (x1 - x0) * t);
            int y = (int) Math.round(y0 + (y1 - y0) * t);
            g.fill(x - half, y - half, x - half + thickness, y - half + thickness, color);
        }
    }
}
