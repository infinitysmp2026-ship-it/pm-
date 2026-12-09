package com.pixy.mutant;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/** config/pixy_mutant_player.json - created with safe defaults on first launch. Cooldowns are in ticks (20 = 1s). */
public final class MutantConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static MutantConfig INSTANCE = new MutantConfig();

    public float modelScale = 1.9f;          // 1.9 -> ~2x taller (hitbox, camera and model all follow)
    public float jumpStrength = 1.4f;        // upward velocity of Super Jump (~7 blocks)
    public float punchDamage = 12f;          // Shockwave Punch damage (also half of it for throws)
    public float shockwaveRange = 9f;
    public float knockbackStrength = 2.0f;
    public float groundSmashRadius = 7f;
    public float groundSmashDamage = 10f;
    public int pillarDurationTicks = 80;
    public int maxPillars = 28;
    public int grabDurationTicks = 100;
    public float grabRange = 5f;
    public float grabMaxHealth = 120f;       // refuse to grab anything tougher (bosses)
    public float throwStrength = 2.4f;
    public float roarRange = 12f;
    public float roarKnockback = 1.8f;
    public float roarDamage = 0f;
    public boolean affectPlayers = true;     // other players are only affected if PvP is on

    public int cooldownSuperJump = 60;
    public int cooldownGroundSmash = 120;
    public int cooldownShockwave = 100;
    public int cooldownGrab = 80;
    public int cooldownRoar = 200;

    public boolean enableSuperJump = true;
    public boolean enableGroundSmash = true;
    public boolean enableShockwave = true;
    public boolean enableGrab = true;
    public boolean enableRoar = true;

    public float particleQuality = 1.0f;     // 0.25 .. 2.0
    public float soundVolume = 1.0f;         // 0 .. 2
    public float cameraShake = 1.0f;         // 0 disables (client side)

    public static MutantConfig get() { return INSTANCE; }

    public static void load() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("pixy_mutant_player.json");
        MutantConfig c = null;
        if (Files.exists(file)) {
            try (Reader r = Files.newBufferedReader(file)) {
                c = GSON.fromJson(r, MutantConfig.class);
            } catch (Exception e) {
                PixyMutantPlayer.LOGGER.warn("Bad config, using defaults", e);
            }
        }
        if (c == null) c = new MutantConfig();
        c.clamp();
        INSTANCE = c;
        try (Writer w = Files.newBufferedWriter(file)) {
            GSON.toJson(c, w);
        } catch (IOException e) {
            PixyMutantPlayer.LOGGER.warn("Could not save config", e);
        }
    }

    private static float cl(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }
    private static int cl(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    private void clamp() {
        modelScale = cl(modelScale, 1.1f, 4f);
        jumpStrength = cl(jumpStrength, 0.4f, 3f);
        punchDamage = cl(punchDamage, 0f, 200f);
        shockwaveRange = cl(shockwaveRange, 2f, 32f);
        knockbackStrength = cl(knockbackStrength, 0f, 8f);
        groundSmashRadius = cl(groundSmashRadius, 2f, 24f);
        groundSmashDamage = cl(groundSmashDamage, 0f, 200f);
        pillarDurationTicks = cl(pillarDurationTicks, 20, 600);
        maxPillars = cl(maxPillars, 0, 64);
        grabDurationTicks = cl(grabDurationTicks, 20, 600);
        grabRange = cl(grabRange, 2f, 12f);
        grabMaxHealth = cl(grabMaxHealth, 1f, 1000f);
        throwStrength = cl(throwStrength, 0.2f, 6f);
        roarRange = cl(roarRange, 2f, 40f);
        roarKnockback = cl(roarKnockback, 0f, 8f);
        roarDamage = cl(roarDamage, 0f, 200f);
        cooldownSuperJump = cl(cooldownSuperJump, 0, 20 * 600);
        cooldownGroundSmash = cl(cooldownGroundSmash, 0, 20 * 600);
        cooldownShockwave = cl(cooldownShockwave, 0, 20 * 600);
        cooldownGrab = cl(cooldownGrab, 0, 20 * 600);
        cooldownRoar = cl(cooldownRoar, 0, 20 * 600);
        particleQuality = cl(particleQuality, 0.25f, 2f);
        soundVolume = cl(soundVolume, 0f, 2f);
        cameraShake = cl(cameraShake, 0f, 3f);
    }
}
