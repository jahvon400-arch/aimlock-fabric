package com.jahvon.aimlock;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Auto Water.
 *
 * - If you are stuck in a cobweb and have a water bucket, water is placed on top of the web
 *   (the water then flows down and washes the web away). Only happens when a valid spot exists.
 * - If you are on fire and have a water bucket, water is placed at your feet.
 * - It waits the "reaction time" from Mod Menu before acting (0 = instant), and then waits a
 *   cooldown before it can act again, so it is never faster than you choose.
 * - H (rebindable) turns the feature on or off.
 *
 * The water is placed by briefly aiming at the right block face for one click, then putting your
 * view straight back where it was, so your camera does not visibly move.
 */
public final class AutoWater {
    private static final double REACH = 4.5;
    private static final int COOLDOWN_AFTER_PLACE = 20; // ticks (1 second)
    private static final int COOLDOWN_AFTER_FAIL = 5;   // ticks
    private static final int INVALID = Integer.MAX_VALUE;

    private static KeyMapping toggleKey;

    /** How many ticks the problem (web / fire) has been going on. */
    private static int waited = 0;
    private static int cooldown = 0;

    private AutoWater() {
    }

    public static void init() {
        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key." + AimLockClient.MOD_ID + ".water_toggle",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_H,
                AimLockClient.CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(AutoWater::onTick);
    }

    private static void onTick(Minecraft client) {
        AimLockConfig config = AimLockConfig.get();

        while (toggleKey.consumeClick()) {
            config.waterEnabled = !config.waterEnabled;
            waited = 0;
            AimLockConfig.save();
            if (client.player != null) {
                client.player.sendSystemMessage(Component.translatable(config.waterEnabled
                        ? "message.aimlock.water_enabled"
                        : "message.aimlock.water_disabled"));
            }
        }

        if (cooldown > 0) {
            cooldown--;
        }

        LocalPlayer self = client.player;
        if (!config.waterEnabled || self == null || client.level == null || client.gameMode == null) {
            waited = 0;
            return;
        }
        if (client.gui.screen() != null || !self.isAlive() || self.isSpectator()) {
            waited = 0;
            return;
        }
        // Water evaporates in the Nether, so there is nothing to do there.
        if (client.level.dimension() == Level.NETHER) {
            waited = 0;
            return;
        }

        boolean needFire = config.waterFire && self.isOnFire() && !self.isInWater();
        List<BlockPos> webs = config.waterWebs ? findWebCells(client, self) : List.of();
        boolean needWeb = !webs.isEmpty();

        if (!needFire && !needWeb) {
            waited = 0;
            return;
        }

        // Reaction time: the problem has to last this many ticks before we react.
        waited++;
        if (waited <= config.waterDelayTicks || cooldown > 0) {
            return;
        }

        // Find the water bucket: off hand, then the selected slot, then the rest of the hotbar.
        Inventory inventory = self.getInventory();
        InteractionHand hand = InteractionHand.MAIN_HAND;
        int bucketSlot = -1;
        if (self.getOffhandItem().is(Items.WATER_BUCKET)) {
            hand = InteractionHand.OFF_HAND;
        } else {
            bucketSlot = findBucketSlot(inventory);
            if (bucketSlot < 0) {
                return; // no water bucket
            }
        }

        // Fire comes first. Otherwise plan for the web.
        Vec3 direction = findAimDirection(client, self, webs, needFire);
        if (direction == null) {
            cooldown = COOLDOWN_AFTER_FAIL; // no valid spot right now
            return;
        }

        int previousSlot = inventory.getSelectedSlot();
        if (hand == InteractionHand.MAIN_HAND && bucketSlot != previousSlot) {
            inventory.setSelectedSlot(bucketSlot);
        }

        float oldYaw = self.getYRot();
        float oldPitch = self.getXRot();
        self.setYRot(yawOf(direction));
        self.setXRot(pitchOf(direction));

        client.gameMode.useItem(self, hand); // the click that places the water

        self.setYRot(oldYaw);
        self.setXRot(oldPitch);
        if (hand == InteractionHand.MAIN_HAND && bucketSlot != previousSlot) {
            inventory.setSelectedSlot(previousSlot);
        }

        cooldown = COOLDOWN_AFTER_PLACE;
        waited = 0;
    }

    private static int findBucketSlot(Inventory inventory) {
        int selected = inventory.getSelectedSlot();
        if (inventory.getItem(selected).is(Items.WATER_BUCKET)) {
            return selected;
        }
        for (int slot = 0; slot < 9; slot++) {
            if (inventory.getItem(slot).is(Items.WATER_BUCKET)) {
                return slot;
            }
        }
        return -1;
    }

    /** Every cobweb block your body is touching. */
    private static List<BlockPos> findWebCells(Minecraft client, LocalPlayer self) {
        AABB box = self.getBoundingBox().deflate(0.001);
        int x0 = Mth.floor(box.minX);
        int x1 = Mth.floor(box.maxX);
        int y0 = Mth.floor(box.minY);
        int y1 = Mth.floor(box.maxY);
        int z0 = Mth.floor(box.minZ);
        int z1 = Mth.floor(box.maxZ);

        List<BlockPos> webs = new ArrayList<>();
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (client.level.getBlockState(pos).is(Blocks.COBWEB)) {
                        webs.add(pos);
                    }
                }
            }
        }
        return webs;
    }

    /**
     * Tries many view directions, asks the game where a click along each one would put the water,
     * and returns the direction whose water spot is best. Returns null if no spot is valid.
     */
    private static Vec3 findAimDirection(Minecraft client, LocalPlayer self, List<BlockPos> webs, boolean fire) {
        Vec3 eye = self.getEyePosition();
        List<Vec3> directions = new ArrayList<>();

        // Straight down and straight up.
        directions.add(new Vec3(0, -1, 0));
        directions.add(new Vec3(0, 1, 0));

        // A ring of directions at several pitches (positive pitch = looking down).
        int[] pitches = {-60, -30, 0, 30, 60, 80};
        for (int pitchDeg : pitches) {
            for (int step = 0; step < 8; step++) {
                double yaw = Math.toRadians(step * 45.0);
                double pitch = Math.toRadians(pitchDeg);
                directions.add(new Vec3(
                        Math.cos(pitch) * Math.sin(yaw),
                        -Math.sin(pitch),
                        Math.cos(pitch) * Math.cos(yaw)));
            }
        }

        // Aim at the middle of every face of the solid blocks right around you.
        BlockPos feet = self.blockPosition();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 2; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos cell = feet.offset(dx, dy, dz);
                    if (client.level.getBlockState(cell).isAir()) {
                        continue;
                    }
                    Vec3 center = Vec3.atCenterOf(cell);
                    int[][] faces = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
                    for (int[] face : faces) {
                        Vec3 target = center.add(face[0] * 0.5, face[1] * 0.5, face[2] * 0.5);
                        Vec3 toward = target.subtract(eye);
                        if (toward.lengthSqr() > 1.0E-4) {
                            directions.add(toward.normalize());
                        }
                    }
                }
            }
        }

        Vec3 best = null;
        int bestScore = INVALID;
        for (Vec3 direction : directions) {
            Vec3 end = eye.add(direction.scale(REACH));
            BlockHitResult hit = client.level.clip(
                    new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, self));
            if (hit.getType() != HitResult.Type.BLOCK) {
                continue;
            }
            // Blocks that can hold water themselves (slabs, stairs...) get waterlogged instead,
            // which is unpredictable here, so skip them.
            if (client.level.getBlockState(hit.getBlockPos()).getBlock() instanceof LiquidBlockContainer) {
                continue;
            }
            BlockPos place = hit.getBlockPos().relative(hit.getDirection());
            int score = scorePlacement(client, self, place, webs, fire);
            if (score < bestScore) {
                bestScore = score;
                best = direction;
            }
        }
        return best;
    }

    /** Lower is better. INVALID means water should not go there. */
    private static int scorePlacement(Minecraft client, LocalPlayer self, BlockPos place,
                                      List<BlockPos> webs, boolean fire) {
        BlockState state = client.level.getBlockState(place);
        boolean free = state.isAir()
                || (state.canBeReplaced(Fluids.WATER) && state.getFluidState().isEmpty());
        if (!free) {
            return INVALID;
        }

        BlockPos feet = self.blockPosition();

        if (fire) {
            if (place.equals(feet)) {
                return 0; // water right at your feet
            }
            if (place.equals(feet.above())) {
                return 1; // water in your head space, flows down onto you
            }
            return INVALID;
        }

        // Web: best is the block right on top of the highest web you are stuck in.
        BlockPos topWeb = webs.get(0);
        for (BlockPos web : webs) {
            if (web.getY() > topWeb.getY()) {
                topWeb = web;
            }
        }
        if (place.equals(topWeb.above())) {
            return 0;
        }
        if (place.equals(feet) || place.equals(feet.above())) {
            return 1;
        }
        // Otherwise: right next to a web (not below it), so the water flows into it.
        for (BlockPos web : webs) {
            int dx = Math.abs(place.getX() - web.getX());
            int dz = Math.abs(place.getZ() - web.getZ());
            int dy = place.getY() - web.getY();
            if (dy >= 0 && dx + dz + Math.abs(dy) == 1) {
                return 2;
            }
        }
        return INVALID;
    }

    private static float yawOf(Vec3 direction) {
        return (float) (Mth.atan2(direction.z, direction.x) * (180.0 / Math.PI)) - 90.0f;
    }

    private static float pitchOf(Vec3 direction) {
        double horizontal = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        return (float) -(Mth.atan2(direction.y, horizontal) * (180.0 / Math.PI));
    }
}
