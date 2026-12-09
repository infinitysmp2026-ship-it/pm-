package com.pixy.mutant;

/** Animation ids shared by server (timing/events) and client (poses). Durations are in ticks. */
public enum MutantAnim {
    TRANSFORM(64, 4, 6, false),
    REVERT(44, 4, 6, false),
    SUPER_JUMP(26, 3, 5, false),
    GROUND_SMASH(46, 4, 6, false),
    DOUBLE_SMASH(50, 4, 6, false),
    SHOCKWAVE(34, 3, 6, false),
    PUNCH_RIGHT(14, 2, 3, false),
    PUNCH_LEFT(14, 2, 3, false),
    GRAB_REACH(14, 3, 0, false),
    GRAB_HOLD(20, 0, 0, true),
    THROW(20, 0, 6, false),
    ROAR(56, 4, 6, false),
    LANDING(12, 2, 4, false),
    HURT(8, 1, 3, false),
    VICTORY(48, 4, 6, false);

    public final int duration, blendIn, blendOut;
    public final boolean loop;

    MutantAnim(int duration, int blendIn, int blendOut, boolean loop) {
        this.duration = duration;
        this.blendIn = blendIn;
        this.blendOut = blendOut;
        this.loop = loop;
    }

    public static MutantAnim byOrdinal(int i) {
        MutantAnim[] v = values();
        return i >= 0 && i < v.length ? v[i] : null;
    }

    public static float smooth(float x) {
        x = Math.max(0f, Math.min(1f, x));
        return x * x * (3f - 2f * x);
    }

    /** 0..1 body-size progress. Used by the server (scale attribute) AND client (part proportions) so they match. */
    public static float growth(MutantAnim a, float tick) {
        if (a == TRANSFORM) return smooth((tick - 6f) / (TRANSFORM.duration - 20f));
        if (a == REVERT) return 1f - smooth((tick - 4f) / (REVERT.duration - 12f));
        return 1f;
    }
}
