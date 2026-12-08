package com.jahvon.aimlock;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;

/**
 * Aim Lock (client only).
 *
 * - The toggle key (default V, rebindable in Controls) turns the mod on or off and clears the lock.
 * - While on, the first player you hit becomes the locked target.
 * - Your view is then pulled toward that one player, by the amount set in Mod Menu.
 * - Hitting anyone else while locked does nothing: only one target at a time.
 * - Flick your mouse sharply away and the lock is released, so you can retreat and heal.
 * - The lock also clears if the target dies, leaves, or gets too far away.
 */
public class AimLockClient implements ClientModInitializer {
    public static final String MOD_ID = "aimlock";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    /** After a flick-release, ignore hits for this many ticks so a stray swing can't re-lock you. */
    private static final int RELOCK_COOLDOWN_TICKS = 30;

    static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

    private static KeyMapping toggleKey;

    /** UUID of the locked player, or null when nothing is locked. */
    private static UUID lockedTarget = null;

    /** Where our own steering left the view last tick; used to measure how far YOU moved it. */
    private static float lastYaw;
    private static float lastPitch;
    private static boolean haveBaseline = false;

    /** Game time before which new hits will not lock on. */
    private static long ignoreHitsUntil = 0L;

    @Override
    public void onInitializeClient() {
        AimLockConfig.load();
        RadarHud.init();
        AutoWater.init();
        OreTracer.init();

        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key." + MOD_ID + ".toggle",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_V,
                CATEGORY));

        // Lock on the first player we hit.
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hitResult) -> {
            if (!level.isClientSide()) {
                return InteractionResult.PASS;
            }
            AimLockConfig config = AimLockConfig.get();
            if (config.enabled
                    && lockedTarget == null
                    && level.getGameTime() >= ignoreHitsUntil
                    && entity instanceof Player victim
                    && victim != player
                    && !victim.isSpectator()) {
                lockedTarget = victim.getUUID();
                haveBaseline = false;
            }
            return InteractionResult.PASS; // never cancel the attack itself
        });

        ClientTickEvents.END_CLIENT_TICK.register(AimLockClient::onTick);
    }

    private static void releaseLock() {
        lockedTarget = null;
        haveBaseline = false;
    }

    private static void onTick(Minecraft client) {
        while (toggleKey.consumeClick()) {
            AimLockConfig config = AimLockConfig.get();
            config.enabled = !config.enabled;
            releaseLock(); // toggling always resets the lock
            ignoreHitsUntil = 0L;
            AimLockConfig.save();
            if (client.player != null) {
                client.player.sendSystemMessage(
                        Component.translatable(config.enabled
                                ? "message.aimlock.enabled"
                                : "message.aimlock.disabled"));
            }
        }

        LocalPlayer self = client.player;
        if (self == null || client.level == null) {
            releaseLock();
            return;
        }

        AimLockConfig config = AimLockConfig.get();
        if (!config.enabled || lockedTarget == null) {
            return;
        }

        Player target = client.level.getPlayerByUUID(lockedTarget);
        if (target == null
                || target.isRemoved()
                || !target.isAlive()
                || target.isSpectator()
                || self.distanceTo(target) > config.releaseDistance) {
            releaseLock();
            return;
        }

        // Don't steer while a menu, chat, or inventory is open, or if we are dead.
        if (client.gui.screen() != null || !self.isAlive() || self.isSpectator()) {
            haveBaseline = false; // re-measure from scratch once control comes back
            return;
        }

        // Auto Water is steering the view right now (placing or picking up water): don't fight it.
        if (AutoWater.isBusy()) {
            haveBaseline = false; // its turning must not count as a flick; re-measure afterwards
            return;
        }

        // Flick-away: how far did the player turn the view since we last steered it?
        if (haveBaseline) {
            float yawMoved = Mth.wrapDegrees(self.getYRot() - lastYaw);
            float pitchMoved = self.getXRot() - lastPitch;
            double moved = Math.hypot(yawMoved, pitchMoved);
            if (moved >= config.breakAwayDegrees) {
                releaseLock();
                ignoreHitsUntil = client.level.getGameTime() + RELOCK_COOLDOWN_TICKS;
                self.sendSystemMessage(Component.translatable("message.aimlock.released"));
                return;
            }
        }

        steerToward(self, target, config.pullFactor());

        lastYaw = self.getYRot();
        lastPitch = self.getXRot();
        haveBaseline = true;
    }

    private static void steerToward(LocalPlayer self, Player target, float factor) {
        Vec3 from = self.getEyePosition();
        Vec3 to = target.getBoundingBox().getCenter();

        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double dz = to.z - from.z;
        double horizontal = Math.sqrt(dx * dx + dz * dz);

        float wantedYaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
        float wantedPitch = (float) -(Mth.atan2(dy, horizontal) * (180.0 / Math.PI));

        float yawError = Mth.wrapDegrees(wantedYaw - self.getYRot());
        float pitchError = wantedPitch - self.getXRot();

        self.setYRot(self.getYRot() + yawError * factor);
        self.setXRot(Mth.clamp(self.getXRot() + pitchError * factor, -90.0f, 90.0f));
    }
}
