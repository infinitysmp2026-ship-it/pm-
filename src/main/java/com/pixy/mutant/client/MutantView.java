package com.pixy.mutant.client;

import com.pixy.mutant.MutantAnim;

/** Per-render-state snapshot filled once per frame per player (reused, no allocation). */
public final class MutantView {
    public float factor;          // 0 = vanilla proportions, 1 = full mutant
    public MutantAnim anim;
    public float animTime;        // ticks, fractional
    public boolean sprinting, airborne, sneaking;
    public float vy;

    public void reset() { factor = 0; anim = null; animTime = 0; sprinting = airborne = sneaking = false; vy = 0; }
}
