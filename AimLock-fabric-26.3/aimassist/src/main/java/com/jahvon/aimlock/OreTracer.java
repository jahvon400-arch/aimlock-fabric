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
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Ore tracer.
 *
 * Press K to turn it on or off, J to switch which ore it looks for. It scans the chunks your game has
 * loaded, finds the nearest block of the chosen ore, and shows an arrow at the bottom of the screen that
 * points to it, with the distance and coordinates.
 *
 * It only reads blocks your game has actually received from the server. It does not see through anything:
 * if a server hides ores (anti-X-ray) or swaps in fake ones, the tracer shows exactly what the server
 * sent, so it can come up empty or point at a fake.
 */
public final class OreTracer {
    public static final int TYPE_COUNT = 5;

    private static final String[] NAMES = {"Diamond", "Ancient Debris", "Emerald", "Gold", "Iron"};
    private static final int[] COLORS = {0xFF40E8FF, 0xFFC08060, 0xFF40FF70, 0xFFFFD84A, 0xFFE8C8A8};

    private static final int MIN_Y = -64;
    private static final int MAX_Y = 255;

    private static KeyMapping toggleKey;
    private static KeyMapping cycleKey;

    /** Ore positions found so far, per chunk. */
    private static final Map<Long, List<BlockPos>> found = new HashMap<>();
    /** Chunks waiting to be scanned (one is scanned per tick, closest first). */
    private static final ArrayDeque<int[]> queue = new ArrayDeque<>();
    private static BlockPos target = null;
    private static int lastType = -1;
    private static int lastRange = -1;

    private OreTracer() {
    }

    public static String typeName(int type) {
        return NAMES[Math.max(0, Math.min(TYPE_COUNT - 1, type))];
    }

    /** Called when the ore type changes (key or Mod Menu): forget what was found. */
    public static void onTypeChanged() {
        found.clear();
        queue.clear();
        target = null;
    }

    public static void init() {
        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key." + AimLockClient.MOD_ID + ".ore_toggle",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_K,
                AimLockClient.CATEGORY));

        cycleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key." + AimLockClient.MOD_ID + ".ore_cycle",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_J,
                AimLockClient.CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(OreTracer::onTick);

        HudElementRegistry.attachElementBefore(
                VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(AimLockClient.MOD_ID, "ore_tracer"),
                OreTracer::extract);
    }

    // ------------------------------------------------------------------ logic

    private static boolean matches(int type, BlockState state) {
        return switch (type) {
            case 0 -> state.is(Blocks.DIAMOND_ORE) || state.is(Blocks.DEEPSLATE_DIAMOND_ORE);
            case 1 -> state.is(Blocks.ANCIENT_DEBRIS);
            case 2 -> state.is(Blocks.EMERALD_ORE) || state.is(Blocks.DEEPSLATE_EMERALD_ORE);
            case 3 -> state.is(Blocks.GOLD_ORE) || state.is(Blocks.DEEPSLATE_GOLD_ORE)
                    || state.is(Blocks.NETHER_GOLD_ORE);
            case 4 -> state.is(Blocks.IRON_ORE) || state.is(Blocks.DEEPSLATE_IRON_ORE);
            default -> false;
        };
    }

    private static long key(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) ^ (chunkZ & 0xFFFFFFFFL);
    }

    private static void onTick(Minecraft client) {
        AimLockConfig config = AimLockConfig.get();
        LocalPlayer self = client.player;

        while (toggleKey.consumeClick()) {
            config.oreEnabled = !config.oreEnabled;
            onTypeChanged();
            AimLockConfig.save();
            if (self != null) {
                self.sendSystemMessage(config.oreEnabled
                        ? Component.translatable("message.aimlock.ore_enabled", typeName(config.oreType))
                        : Component.translatable("message.aimlock.ore_disabled"));
            }
        }
        while (cycleKey.consumeClick()) {
            config.oreType = (config.oreType + 1) % TYPE_COUNT;
            onTypeChanged();
            AimLockConfig.save();
            if (self != null) {
                self.sendSystemMessage(Component.translatable("message.aimlock.ore_type", typeName(config.oreType)));
            }
        }

        if (!config.oreEnabled || self == null || client.level == null) {
            target = null;
            return;
        }

        if (config.oreType != lastType || config.oreRangeChunks != lastRange) {
            onTypeChanged();
            lastType = config.oreType;
            lastRange = config.oreRangeChunks;
        }

        if (queue.isEmpty()) {
            refillQueue(client, self, config);
        }
        scanOneChunk(client, config);
        target = findNearest(client, self, config);
    }

    /** Lists the loaded chunks around you, closest first, and forgets chunks that are now too far. */
    private static void refillQueue(Minecraft client, LocalPlayer self, AimLockConfig config) {
        int centerX = self.blockPosition().getX() >> 4;
        int centerZ = self.blockPosition().getZ() >> 4;
        int radius = config.oreRangeChunks;

        // Drop cached chunks outside the range.
        List<Long> stale = new ArrayList<>();
        for (Long k : found.keySet()) {
            int cx = (int) (k >> 32);
            int cz = (int) (long) k; // low 32 bits
            if (Math.abs(cx - centerX) > radius + 1 || Math.abs(cz - centerZ) > radius + 1) {
                stale.add(k);
            }
        }
        for (Long k : stale) {
            found.remove(k);
        }

        List<int[]> offsets = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                offsets.add(new int[]{dx, dz});
            }
        }
        offsets.sort(Comparator.comparingInt(a -> a[0] * a[0] + a[1] * a[1]));

        for (int[] offset : offsets) {
            int cx = centerX + offset[0];
            int cz = centerZ + offset[1];
            if (client.level.hasChunk(cx, cz)) {
                queue.add(new int[]{cx, cz});
            }
        }
    }

    private static void scanOneChunk(Minecraft client, AimLockConfig config) {
        int[] chunk = queue.poll();
        if (chunk == null || !client.level.hasChunk(chunk[0], chunk[1])) {
            return;
        }

        List<BlockPos> hits = new ArrayList<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int baseX = chunk[0] << 4;
        int baseZ = chunk[1] << 4;
        for (int y = MIN_Y; y <= MAX_Y; y++) {
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    pos.set(baseX + x, y, baseZ + z);
                    if (matches(config.oreType, client.level.getBlockState(pos))) {
                        hits.add(pos.immutable());
                    }
                }
            }
        }
        found.put(key(chunk[0], chunk[1]), hits);
    }

    private static BlockPos findNearest(Minecraft client, LocalPlayer self, AimLockConfig config) {
        double px = self.getX();
        double py = self.getY();
        double pz = self.getZ();

        BlockPos best = null;
        List<BlockPos> bestList = null;
        double bestDistance = Double.MAX_VALUE;
        for (List<BlockPos> list : found.values()) {
            for (BlockPos p : list) {
                double dx = p.getX() + 0.5 - px;
                double dy = p.getY() + 0.5 - py;
                double dz = p.getZ() + 0.5 - pz;
                double distance = dx * dx + dy * dy + dz * dz;
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = p;
                    bestList = list;
                }
            }
        }

        // If it was mined (or changed) since we scanned, forget it and pick the next one next tick.
        if (best != null && !matches(config.oreType, client.level.getBlockState(best))) {
            bestList.remove(best);
            return null;
        }
        return best;
    }

    // ---------------------------------------------------------------- drawing

    private static void extract(GuiGraphicsExtractor graphics, DeltaTracker tickCounter) {
        AimLockConfig config = AimLockConfig.get();
        if (!config.oreEnabled) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        LocalPlayer self = client.player;
        if (self == null || client.level == null) {
            return;
        }

        int centerX = client.getWindow().getGuiScaledWidth() / 2;
        int bottomY = client.getWindow().getGuiScaledHeight() - 70;
        int color = COLORS[Math.max(0, Math.min(TYPE_COUNT - 1, config.oreType))];
        String name = typeName(config.oreType);

        // Panel behind the arrow and text.
        int panelLeft = centerX - 75;
        int panelTop = bottomY - 44;
        graphics.fill(panelLeft - 1, panelTop - 1, panelLeft + 151, panelTop + 91, 0xFFFFFFFF);
        graphics.fill(panelLeft, panelTop, panelLeft + 150, panelTop + 90, 0xCC101418);

        if (target == null) {
            String text = queue.isEmpty() && found.isEmpty()
                    ? Component.translatable("hud.aimlock.ore_scanning").getString()
                    : Component.translatable("hud.aimlock.ore_none", name).getString();
            graphics.text(client.font, text, centerX - client.font.width(text) / 2, bottomY - 4, 0xFFAAAAAA, true);
            return;
        }

        double dx = target.getX() + 0.5 - self.getX();
        double dy = target.getY() + 0.5 - self.getY();
        double dz = target.getZ() + 0.5 - self.getZ();
        double horizontal = Math.hypot(dx, dz);
        int distance = (int) Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz));

        // Arrow: points to the ore relative to where you are facing (up = straight ahead).
        if (horizontal < 1.5) {
            String text = Component.translatable(dy > 0 ? "hud.aimlock.ore_above" : "hud.aimlock.ore_below").getString();
            graphics.text(client.font, text, centerX - client.font.width(text) / 2, bottomY - 6, color, true);
        } else {
            double yaw = Math.toRadians(self.getYRot());
            double sin = Math.sin(yaw);
            double cos = Math.cos(yaw);
            double forward = dx * -sin + dz * cos;
            double right = dx * -cos + dz * -sin;
            double angle = Math.atan2(right, forward);
            double dirX = Math.sin(angle);
            double dirY = -Math.cos(angle);

            double tipX = centerX + dirX * 22;
            double tipY = bottomY + dirY * 22;
            double tailX = centerX - dirX * 14;
            double tailY = bottomY - dirY * 14;
            double headLen = 13.0;
            double wing = Math.toRadians(30);
            double backX = -dirX;
            double backY = -dirY;
            double leftX = tipX + (backX * Math.cos(wing) - backY * Math.sin(wing)) * headLen;
            double leftY = tipY + (backX * Math.sin(wing) + backY * Math.cos(wing)) * headLen;
            double rightX = tipX + (backX * Math.cos(-wing) - backY * Math.sin(-wing)) * headLen;
            double rightY = tipY + (backX * Math.sin(-wing) + backY * Math.cos(-wing)) * headLen;

            RadarHud.thickLine(graphics, tailX, tailY, tipX, tipY, 8, 0xFF000000);
            RadarHud.thickLine(graphics, tipX, tipY, leftX, leftY, 8, 0xFF000000);
            RadarHud.thickLine(graphics, tipX, tipY, rightX, rightY, 8, 0xFF000000);
            RadarHud.thickLine(graphics, tailX, tailY, tipX, tipY, 4, color);
            RadarHud.thickLine(graphics, tipX, tipY, leftX, leftY, 4, color);
            RadarHud.thickLine(graphics, tipX, tipY, rightX, rightY, 4, color);
        }

        // Text: name and distance, then coordinates and up/down.
        String line1 = name + "  " + distance + "m";
        graphics.text(client.font, line1, centerX - client.font.width(line1) / 2, bottomY + 28, color, true);

        int vertical = (int) Math.round(dy);
        String upDown = vertical == 0 ? "level" : (vertical > 0 ? vertical + " up" : (-vertical) + " down");
        String line2 = target.getX() + " " + target.getY() + " " + target.getZ() + "  (" + upDown + ")";
        graphics.text(client.font, line2, centerX - client.font.width(line2) / 2, bottomY + 40, 0xFFCCCCCC, true);
    }
}
