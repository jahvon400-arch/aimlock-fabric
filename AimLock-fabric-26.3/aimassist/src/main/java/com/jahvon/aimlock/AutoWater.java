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
 * Auto Water (assist mode: YOU do the clicks).
 *
 * When you are stuck in a cobweb or on fire (and have a water bucket), it sets everything up:
 *
 *   1. pulls out the water bucket
 *   2. smoothly turns your view to the right spot (Aim Lock is paused) and holds it there
 *   3. YOU right-click to place the water
 *   4. it waits for the web to wash away / the fire to go out
 *   5. it turns your view to the water and holds it there
 *   6. YOU right-click to pick the water back up
 *   7. it turns your view back to where you were looking and puts your hotbar slot back
 *
 * It never clicks for you. Scroll to another hotbar slot, or press H, to cancel at any time.
 * If you do not click within a few seconds it gives up and gives you your view back.
 */
public final class AutoWater {
    private static final double REACH = 4.5;
    private static final int COOLDOWN_AFTER_DONE = 20;   // ticks (1 second)
    private static final int COOLDOWN_AFTER_FAIL = 5;    // ticks
    private static final int COOLDOWN_AFTER_CANCEL = 40; // ticks (2 seconds)
    private static final int INVALID = Integer.MAX_VALUE;

    /** A turn counts as finished when the view is within this many degrees of the target. */
    private static final double ARRIVE_DEGREES = 2.5;
    /** Smallest turn per tick, so a turn never drags on forever. */
    private static final double MIN_TURN_STEP = 2.0;
    private static final int MAX_TURN_TICKS = 40;

    private static final int MIN_WAIT_TICKS = 6;
    private static final int MAX_WAIT_TICKS = 40;
    /** How long it waits for your click before giving up (ticks). */
    private static final int PLACE_CLICK_TICKS = 100;
    private static final int PICKUP_CLICK_TICKS = 100;

    private enum Phase { IDLE, AIM_PLACE, WAIT_FOR_WATER, AIM_PICKUP, TURN_BACK }

    /** Where to look, and which block the water will end up in if you click there. */
    private record Plan(Vec3 direction, BlockPos place) {
    }

    private static KeyMapping toggleKey;

    /** How many ticks the problem (web / fire) has lasted; used for the reaction time. */
    private static int waited = 0;
    private static int cooldown = 0;

    // ---- state of the running sequence ----
    private static Phase phase = Phase.IDLE;
    private static int phaseTicks = 0;
    private static boolean fireMode = false;
    private static InteractionHand hand = InteractionHand.MAIN_HAND;
    private static int bucketSlot = -1;
    private static int previousSlot = -1;
    private static boolean switchedSlot = false;
    private static float startYaw = 0f;
    private static float startPitch = 0f;
    private static Plan plan = null;
    private static BlockPos waterCell = null;

    private AutoWater() {
    }

    /** True while Auto Water is steering the camera. Aim Lock stays out of the way. */
    public static boolean isBusy() {
        return phase != Phase.IDLE;
    }

    public static void init() {
        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key." + AimLockClient.MOD_ID + ".water_toggle",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_H,
                AimLockClient.CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(AutoWater::onTick);
    }

    // ------------------------------------------------------------------ tick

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
        boolean unavailable = !config.waterEnabled
                || self == null
                || client.level == null
                || client.gui.screen() != null
                || !self.isAlive()
                || self.isSpectator()
                || client.level.dimension() == Level.NETHER; // water evaporates there
        if (unavailable) {
            if (phase != Phase.IDLE) {
                abort(self);
            }
            waited = 0;
            return;
        }

        if (phase == Phase.IDLE) {
            startIfNeeded(client, self, config);
        } else {
            advance(client, self, config);
        }
    }

    // ----------------------------------------------------------------- start

    private static void startIfNeeded(Minecraft client, LocalPlayer self, AimLockConfig config) {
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
        InteractionHand useHand = InteractionHand.MAIN_HAND;
        int slot = -1;
        if (self.getOffhandItem().is(Items.WATER_BUCKET)) {
            useHand = InteractionHand.OFF_HAND;
        } else {
            slot = findBucketSlot(inventory);
            if (slot < 0) {
                return; // no water bucket
            }
        }

        Plan first = findPlan(client, self, webs, needFire, null);
        if (first == null) {
            cooldown = COOLDOWN_AFTER_FAIL; // no valid spot right now
            return;
        }

        // Start: remember where we were looking and what we were holding, then pull out the bucket.
        fireMode = needFire;
        hand = useHand;
        bucketSlot = slot;
        previousSlot = inventory.getSelectedSlot();
        switchedSlot = false;
        if (hand == InteractionHand.MAIN_HAND && slot != previousSlot) {
            inventory.setSelectedSlot(slot);
            switchedSlot = true;
        }
        startYaw = self.getYRot();
        startPitch = self.getXRot();
        plan = first;
        waterCell = first.place();
        phase = Phase.AIM_PLACE;
        phaseTicks = 0;
    }

    // --------------------------------------------------------------- advance

    private static void advance(Minecraft client, LocalPlayer self, AimLockConfig config) {
        phaseTicks++;

        // If you pick a different hotbar slot yourself, that means "stop": hand control straight back.
        if (hand == InteractionHand.MAIN_HAND && self.getInventory().getSelectedSlot() != bucketSlot) {
            switchedSlot = false; // do not override the slot you just chose
            phase = Phase.IDLE;
            phaseTicks = 0;
            cooldown = COOLDOWN_AFTER_CANCEL;
            waited = 0;
            return;
        }

        switch (phase) {
            case AIM_PLACE -> aimForPlace(client, self, config);
            case WAIT_FOR_WATER -> waitForWater(client, self, config);
            case AIM_PICKUP -> aimForPickup(client, self, config);
            case TURN_BACK -> turnBack(self, config);
            default -> {
            }
        }
    }

    /** Hold the view on the water spot until YOU place the water. */
    private static void aimForPlace(Minecraft client, LocalPlayer self, AimLockConfig config) {
        // Did you place the water? (Check before re-planning, because the plan changes once water is there.)
        if (client.level.getFluidState(waterCell).isSource()) {
            phase = Phase.WAIT_FOR_WATER;
            phaseTicks = 0;
            return;
        }
        if (self.getItemInHand(hand).is(Items.BUCKET)) {
            // The bucket just emptied, so water went somewhere very close to the plan.
            BlockPos found = findNearbySource(client, waterCell);
            if (found != null) {
                waterCell = found;
                phase = Phase.WAIT_FOR_WATER;
                phaseTicks = 0;
                return;
            }
        }

        if (phaseTicks > PLACE_CLICK_TICKS) {
            beginTurnBack(); // you did not click, give the view back
            return;
        }

        List<BlockPos> webs = (!fireMode && config.waterWebs) ? findWebCells(client, self) : List.of();
        boolean stillFire = fireMode && self.isOnFire() && !self.isInWater();
        boolean stillWeb = !fireMode && !webs.isEmpty();
        if (!stillFire && !stillWeb) {
            beginTurnBack(); // the problem went away on its own
            return;
        }

        // Re-plan every tick (you may be moving). The current direction wins ties, so it stays steady.
        Plan better = findPlan(client, self, webs, fireMode, plan.direction());
        if (better == null) {
            beginTurnBack();
            return;
        }
        plan = better;
        waterCell = better.place();

        float targetYaw = yawOf(plan.direction());
        float targetPitch = pitchOf(plan.direction());
        if (turnToward(self, targetYaw, targetPitch, config.waterTurnSpeed)) {
            // Lined up: hold the view exactly on target so your click lands in the right place.
            self.setYRot(targetYaw);
            self.setXRot(targetPitch);
        }
    }

    /** After the water is down: wait for the web to wash away / the fire to go out. */
    private static void waitForWater(Minecraft client, LocalPlayer self, AimLockConfig config) {
        boolean cleared = fireMode ? !self.isOnFire() : findWebCells(client, self).isEmpty();
        if ((cleared && phaseTicks >= MIN_WAIT_TICKS) || phaseTicks >= MAX_WAIT_TICKS) {
            // Only line up the pick-up if the bucket is empty (in creative it stays full) and the
            // water source we placed is still there.
            if (config.waterPickup
                    && self.getItemInHand(hand).is(Items.BUCKET)
                    && client.level.getFluidState(waterCell).isSource()
                    && findPickupDirection(client, self, waterCell) != null) {
                phase = Phase.AIM_PICKUP;
                phaseTicks = 0;
                return;
            }
            beginTurnBack();
        }
    }

    /** Hold the view on the water until YOU pick it up. */
    private static void aimForPickup(Minecraft client, LocalPlayer self, AimLockConfig config) {
        if (!client.level.getFluidState(waterCell).isSource()) {
            beginTurnBack(); // the water is gone, so it was picked up
            return;
        }
        if (phaseTicks > PICKUP_CLICK_TICKS) {
            beginTurnBack(); // you did not click, leave the water and give the view back
            return;
        }
        Vec3 direction = findPickupDirection(client, self, waterCell);
        if (direction == null) {
            beginTurnBack();
            return;
        }

        float targetYaw = yawOf(direction);
        float targetPitch = pitchOf(direction);
        if (turnToward(self, targetYaw, targetPitch, config.waterTurnSpeed)) {
            self.setYRot(targetYaw);
            self.setXRot(targetPitch);
        }
    }

    private static void beginTurnBack() {
        phase = Phase.TURN_BACK;
        phaseTicks = 0;
    }

    private static void turnBack(LocalPlayer self, AimLockConfig config) {
        boolean arrived = turnToward(self, startYaw, startPitch, config.waterTurnSpeed);
        if (arrived || phaseTicks > MAX_TURN_TICKS) {
            self.setYRot(startYaw);
            self.setXRot(startPitch);
            finish(self);
        }
    }

    private static void finish(LocalPlayer self) {
        restoreSlot(self);
        phase = Phase.IDLE;
        phaseTicks = 0;
        cooldown = COOLDOWN_AFTER_DONE;
        waited = 0;
    }

    /** Stop right now (menu opened, died, feature turned off...) and give the hotbar back. */
    private static void abort(LocalPlayer self) {
        restoreSlot(self);
        phase = Phase.IDLE;
        phaseTicks = 0;
        cooldown = COOLDOWN_AFTER_FAIL;
        waited = 0;
    }

    private static void restoreSlot(LocalPlayer self) {
        if (self != null && switchedSlot && previousSlot >= 0) {
            self.getInventory().setSelectedSlot(previousSlot);
        }
        switchedSlot = false;
    }

    // --------------------------------------------------------------- turning

    /**
     * Turns the view part of the way toward the target (fast at first, slowing down as it gets close),
     * so it looks like a real head turn. Returns true once the view is close enough.
     * A turn speed of 100 means "instant".
     */
    private static boolean turnToward(LocalPlayer self, float targetYaw, float targetPitch, int speedPercent) {
        float yawError = Mth.wrapDegrees(targetYaw - self.getYRot());
        float pitchError = targetPitch - self.getXRot();
        double error = Math.hypot(yawError, pitchError);
        if (error <= ARRIVE_DEGREES) {
            return true;
        }

        double factor = Mth.clamp(speedPercent, 1, 100) / 100.0;
        double step = Math.min(Math.max(error * factor, MIN_TURN_STEP), error);
        double scale = step / error;

        self.setYRot((float) (self.getYRot() + yawError * scale));
        self.setXRot(Mth.clamp((float) (self.getXRot() + pitchError * scale), -90.0f, 90.0f));

        return (error - step) <= ARRIVE_DEGREES;
    }

    private static float yawOf(Vec3 direction) {
        return (float) (Mth.atan2(direction.z, direction.x) * (180.0 / Math.PI)) - 90.0f;
    }

    private static float pitchOf(Vec3 direction) {
        double horizontal = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        return (float) -(Mth.atan2(direction.y, horizontal) * (180.0 / Math.PI));
    }

    // -------------------------------------------------------------- searching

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

    /** The water source closest to the given cell (within 2 blocks), or null. */
    private static BlockPos findNearbySource(Minecraft client, BlockPos around) {
        BlockPos best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    BlockPos pos = around.offset(dx, dy, dz);
                    if (client.level.getFluidState(pos).isSource()) {
                        int distance = dx * dx + dy * dy + dz * dz;
                        if (distance < bestDistance) {
                            bestDistance = distance;
                            best = pos;
                        }
                    }
                }
            }
        }
        return best;
    }

    /**
     * Tries many view directions, asks the game where a click along each one would put the water,
     * and returns the best one. The preferred direction (if any) is tried first and wins ties.
     * Returns null if no spot is valid.
     */
    private static Plan findPlan(Minecraft client, LocalPlayer self, List<BlockPos> webs,
                                 boolean fire, Vec3 preferred) {
        Vec3 eye = self.getEyePosition();
        List<Vec3> directions = new ArrayList<>();

        if (preferred != null) {
            directions.add(preferred);
        }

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
        int[][] faces = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 2; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos cell = feet.offset(dx, dy, dz);
                    if (client.level.getBlockState(cell).isAir()) {
                        continue;
                    }
                    Vec3 center = Vec3.atCenterOf(cell);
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

        Vec3 bestDirection = null;
        BlockPos bestPlace = null;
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
            if (score < bestScore) { // strict: earlier directions win ties
                bestScore = score;
                bestDirection = direction;
                bestPlace = place;
            }
        }
        return bestDirection == null ? null : new Plan(bestDirection, bestPlace);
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

        if (webs.isEmpty()) {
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

    /**
     * Where to look so that an empty bucket click scoops up the water source in the given cell.
     * Returns null if no click from here would hit it.
     */
    private static Vec3 findPickupDirection(Minecraft client, LocalPlayer self, BlockPos cell) {
        Vec3 eye = self.getEyePosition();
        List<Vec3> directions = new ArrayList<>();
        directions.add(new Vec3(0, -1, 0)); // the natural "look down" case
        double[] heights = {0.5, 0.75, 0.25};
        for (double height : heights) {
            Vec3 target = new Vec3(cell.getX() + 0.5, cell.getY() + height, cell.getZ() + 0.5);
            Vec3 toward = target.subtract(eye);
            if (toward.lengthSqr() > 1.0E-4) {
                directions.add(toward.normalize());
            }
        }

        for (Vec3 direction : directions) {
            Vec3 end = eye.add(direction.scale(REACH));
            // Same kind of ray an empty bucket uses: it only "sees" water sources.
            BlockHitResult hit = client.level.clip(
                    new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, self));
            if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(cell)) {
                return direction;
            }
        }
        return null;
    }
}
