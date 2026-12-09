package com.pixy.mutant;

import java.util.UUID;

/** Per-player server-side state. Not persisted on purpose: a world reload safely resets to NORMAL. */
final class MutantData {
    MutantState state = MutantState.NORMAL;
    MutantAnim anim;
    int animTick;
    float progress;          // 0..1 size progress
    int stall;               // ticks the transformation waited for free space
    final int[] cd = new int[Ability.values().length];
    UUID grabbed;
    boolean holding;
    int grabTicks;
    boolean airborne;
    float maxFall;
    double lastX, lastZ, stepAcc;
    int breath = 60;
    int inputLock;
    boolean leftNext;
}
