package com.jahvon.aimlock;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/** Tiny JSON config stored at config/aimlock.json. */
public final class AimLockConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("aimlock.json");

    private static AimLockConfig instance = new AimLockConfig();

    /** Master switch, flipped by the toggle key. */
    public boolean enabled = true;

    /** 1 (very mild) to 100 (full lock-on). */
    public int strength = 50;

    /**
     * Flick-away release. If you turn your view by at least this many degrees
     * in a single tick, the lock is dropped. Lower = easier to break free.
     */
    public int breakAwayDegrees = 35;

    /** The lock is dropped if the target gets farther away than this (blocks). */
    public double releaseDistance = 24.0;

    /** Radar feature on/off (the O key and Mod Menu). */
    public boolean radarEnabled = true;

    /** How long the radar stays up after pressing U. 0 = until you press U again. */
    public int radarSeconds = 8;

    /** Radar square size in pixels. */
    public int radarSize = 110;

    /** How far the radar sees, in blocks. Players beyond it are pinned to the edge. */
    public int radarRange = 64;

    /** Length of the big red arrow in pixels. */
    public int arrowSize = 70;

    /** Ore tracer on/off (the K key and Mod Menu). */
    public boolean oreEnabled = false;

    /** Which ore the tracer looks for: 0 diamond, 1 ancient debris, 2 emerald, 3 gold, 4 iron. */
    public int oreType = 0;

    /** How far the tracer scans around you, in chunks (16 blocks each). */
    public int oreRangeChunks = 5;

    /** Auto Water on/off (the H key and Mod Menu). New configs start with it off. */
    public boolean waterEnabled = false;

    /** Put water on cobwebs you are stuck in. */
    public boolean waterWebs = true;

    /** Put water at your feet when you are on fire. */
    public boolean waterFire = true;

    /** Reaction time in game ticks (20 ticks = 1 second) before auto water acts. 0 = instant. */
    public int waterDelayTicks = 4;

    /** How fast the view turns during Auto Water, 10 (slow and smooth) to 100 (instant). */
    public int waterTurnSpeed = 40;

    /** After the web is gone / the fire is out, turn your view to the water so you can pick it up. */
    public boolean waterPickup = true;

    public static AimLockConfig get() {
        return instance;
    }

    public static void load() {
        if (Files.exists(FILE)) {
            try (Reader reader = Files.newBufferedReader(FILE)) {
                AimLockConfig loaded = GSON.fromJson(reader, AimLockConfig.class);
                if (loaded != null) {
                    instance = loaded;
                }
            } catch (IOException | RuntimeException e) {
                AimLockClient.LOGGER.warn("Could not read aimlock.json, using defaults", e);
            }
        }
        instance.strength = Math.max(1, Math.min(100, instance.strength));
        instance.breakAwayDegrees = Math.max(10, Math.min(120, instance.breakAwayDegrees));
        instance.radarSeconds = Math.max(0, Math.min(60, instance.radarSeconds));
        instance.radarSize = Math.max(70, Math.min(200, instance.radarSize));
        instance.radarRange = Math.max(16, Math.min(128, instance.radarRange));
        instance.arrowSize = Math.max(30, Math.min(150, instance.arrowSize));
        instance.waterDelayTicks = Math.max(0, Math.min(20, instance.waterDelayTicks));
        instance.waterTurnSpeed = Math.max(10, Math.min(100, instance.waterTurnSpeed));
        instance.oreType = Math.max(0, Math.min(OreTracer.TYPE_COUNT - 1, instance.oreType));
        instance.oreRangeChunks = Math.max(2, Math.min(8, instance.oreRangeChunks));
        if (instance.releaseDistance < 4.0) {
            instance.releaseDistance = 4.0;
        }
        save();
    }

    public static void save() {
        try (Writer writer = Files.newBufferedWriter(FILE)) {
            GSON.toJson(instance, writer);
        } catch (IOException e) {
            AimLockClient.LOGGER.warn("Could not write aimlock.json", e);
        }
    }

    /**
     * How much of the remaining angle is closed each tick.
     * Squared so the low end of the slider is genuinely gentle:
     * 10 -> 1%, 25 -> 6%, 50 -> 25%, 75 -> 56%, 100 -> 100% (hard lock).
     */
    public float pullFactor() {
        float s = strength / 100.0f;
        return Math.max(0.005f, s * s);
    }
}
