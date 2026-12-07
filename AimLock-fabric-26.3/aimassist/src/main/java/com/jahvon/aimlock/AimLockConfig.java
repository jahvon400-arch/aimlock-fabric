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
