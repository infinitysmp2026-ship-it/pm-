package com.pixy.mutant.client;

import com.pixy.mutant.MutantConfig;

public final class Shake {
    private static float intensity;
    private static int ticks, total = 1;

    public static void add(float i, int t) {
        i *= MutantConfig.get().cameraShake;
        if (i > current()) { intensity = i; ticks = t; total = Math.max(1, t); }
    }

    public static float current() { return ticks > 0 ? intensity * ticks / total : 0f; }
    public static void tick() { if (ticks > 0) ticks--; }

    /** degrees of rotation noise */
    public static float yaw() { double t = System.nanoTime() * 1e-9; return (float) (Math.sin(t * 61) + 0.5 * Math.sin(t * 37)) * current() * 1.6f; }
    public static float pitch() { double t = System.nanoTime() * 1e-9; return (float) (Math.cos(t * 53) + 0.5 * Math.sin(t * 29)) * current() * 1.6f; }
}
