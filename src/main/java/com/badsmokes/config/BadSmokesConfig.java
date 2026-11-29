package com.badsmokes.config;

import com.badsmokes.BadSmokes;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * config/badsmokes.json. Read once at startup; missing keys fall back to the
 * defaults below and the file is rewritten so new options always show up.
 */
public final class BadSmokesConfig {

    // ── Client ───────────────────────────────────────────────────────────────
    /** 0 = no smoke particles, 1 = normal, 2 = double. */
    public float particleDensity = 1.0f;
    /** Pop a toast when a guide step unlocks. */
    public boolean tutorialToasts = true;
    /** Show the habit (tolerance) meter next to the hotbar. */
    public boolean showHabitMeter = true;
    /** The soft colour wash at the screen edges while High. */
    public boolean highScreenEffects = true;
    /** Random silly thoughts in the action bar while High. */
    public boolean highThoughts = true;

    // ── Gameplay (server) ────────────────────────────────────────────────────
    /** Multiplier on how long the smoking effects last. */
    public float effectStrength = 1.0f;
    /** Tolerance + withdrawal. Off = smoke as much as you like, no cravings. */
    public boolean addiction = true;
    /** Rain and water put out lit smokes held in your hands. */
    public boolean rainPutsOutSmokes = true;
    /** Lit smokes dropped on the ground can set flammable blocks alight. */
    public boolean buttsStartFires = true;
    /** Chance per second that a dropped lit smoke ignites what it lies on. */
    public float buttFireChance = 0.015f;
    /** Finished smokes are flicked away and lie around as litter until swept up. */
    public boolean buttLitter = true;
    /** Tobacconist villagers smoke at their table (client only, cosmetic). */
    public boolean villagersSmoke = true;
    /** Drying rack speed multiplier (2 = twice as fast). */
    public float dryingSpeed = 1.0f;
    /** Humidor speed multiplier (2 = twice as fast). */
    public float agingSpeed = 1.0f;

    private static BadSmokesConfig instance = new BadSmokesConfig();

    public static BadSmokesConfig get() { return instance; }

    public static void load() {
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        Path file = FabricLoader.getInstance().getConfigDir().resolve("badsmokes.json");
        try {
            if (Files.exists(file)) {
                try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    BadSmokesConfig read = gson.fromJson(r, BadSmokesConfig.class);
                    if (read != null) instance = read;
                }
            }
            instance.clamp();
            try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                gson.toJson(instance, w);
            }
        } catch (Exception e) {
            BadSmokes.LOGGER.warn("[Bad Smokes] could not read config/badsmokes.json, using defaults", e);
            instance = new BadSmokesConfig();
        }
    }

    /** A fresh copy with every option at its default (for "reset"). */
    public static BadSmokesConfig defaults() {
        return new BadSmokesConfig();
    }

    /** Writes the current settings to config/badsmokes.json. */
    public static void save() {
        instance.clamp();
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        Path file = FabricLoader.getInstance().getConfigDir().resolve("badsmokes.json");
        try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            gson.toJson(instance, w);
        } catch (Exception e) {
            BadSmokes.LOGGER.warn("[Bad Smokes] could not save config/badsmokes.json", e);
        }
    }

    private void clamp() {
        particleDensity = Math.max(0f, Math.min(2f, particleDensity));
        effectStrength = Math.max(0f, Math.min(5f, effectStrength));
        buttFireChance = Math.max(0f, Math.min(1f, buttFireChance));
        dryingSpeed = Math.max(0.1f, Math.min(20f, dryingSpeed));
        agingSpeed = Math.max(0.1f, Math.min(20f, agingSpeed));
    }
}
