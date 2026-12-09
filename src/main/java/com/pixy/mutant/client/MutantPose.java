package com.pixy.mutant.client;

import com.pixy.mutant.MutantAnim;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.state.BipedEntityRenderState;

import java.util.EnumMap;

/**
 * Procedural mutant rig: proportions, hunched posture, movement layers and keyframed ability animations
 * blended on top with ease-in/ease-out weights. Works for any skin because only ModelPart transforms change
 * (UVs, skin and overlay layers are untouched).
 *
 * Pose channels (radians): body xyz, head xy (offsets on top of the look direction), right arm xyz, left arm xyz,
 * right leg x/z, left leg x/z, dy (pixels the hips drop). Arm roll is in raw model space
 * (right arm: +out, left arm: -out).
 */
public final class MutantPose {
    private static final float D2R = (float) (Math.PI / 180.0);
    static final int BX = 0, BY = 1, BZ = 2, HX = 3, HY = 4, RAX = 5, RAY = 6, RAZ = 7, LAX = 8, LAY = 9, LAZ = 10,
            RLX = 11, RLZ = 12, LLX = 13, LLZ = 14, DY = 15, N = 16;

    private static final float[] BUF = new float[N], SAMPLE = new float[N];
    private static final float[] REST = new float[N];
    static {
        REST[BX] = 16 * D2R;
        REST[RAX] = LAXV(-6); REST[LAX] = LAXV(-6);
        REST[RAZ] = 14 * D2R; REST[LAZ] = -14 * D2R;
    }
    private static float LAXV(float deg) { return deg * D2R; }

    // ------------------------------------------------------------------ keyframe builder

    private static final class Key {
        final float t; final float[] p = REST.clone();
        Key(float t) { this.t = t; }
        Key body(float x, float y, float z) { p[BX] = x * D2R; p[BY] = y * D2R; p[BZ] = z * D2R; return this; }
        Key head(float x, float y) { p[HX] = x * D2R; p[HY] = y * D2R; return this; }
        Key arms(float pitch, float out) { p[RAX] = p[LAX] = pitch * D2R; p[RAZ] = out * D2R; p[LAZ] = -out * D2R; p[RAY] = p[LAY] = 0; return this; }
        Key rArm(float x, float y, float z) { p[RAX] = x * D2R; p[RAY] = y * D2R; p[RAZ] = z * D2R; return this; }
        Key lArm(float x, float y, float z) { p[LAX] = x * D2R; p[LAY] = y * D2R; p[LAZ] = z * D2R; return this; }
        Key legs(float r, float l, float spread) { p[RLX] = r * D2R; p[LLX] = l * D2R; p[RLZ] = spread * D2R; p[LLZ] = -spread * D2R; return this; }
        Key dy(float d) { p[DY] = d; return this; }
        Key at(float time) { Key k = new Key(time); System.arraycopy(p, 0, k.p, 0, N); return k; }
        Key mirrored() {
            Key k = new Key(t);
            float[] s = p, m = k.p;
            m[BX] = s[BX]; m[BY] = -s[BY]; m[BZ] = -s[BZ]; m[HX] = s[HX]; m[HY] = -s[HY];
            m[RAX] = s[LAX]; m[RAY] = -s[LAY]; m[RAZ] = -s[LAZ];
            m[LAX] = s[RAX]; m[LAY] = -s[RAY]; m[LAZ] = -s[RAZ];
            m[RLX] = s[LLX]; m[RLZ] = -s[LLZ]; m[LLX] = s[RLX]; m[LLZ] = -s[RLZ];
            m[DY] = s[DY];
            return k;
        }
    }

    private static Key k(float t) { return new Key(t); }
    private static final EnumMap<MutantAnim, Key[]> TRACKS = new EnumMap<>(MutantAnim.class);

    static {
        TRACKS.put(MutantAnim.TRANSFORM, new Key[]{
                k(0),
                k(10).body(26, 0, 0).head(12, 0).arms(-8, 34).dy(1.5f).legs(-6, -6, 6),
                k(26).body(42, 0, 0).head(18, 0).arms(-22, 62).dy(2.5f).legs(-14, -14, 9),
                k(36).body(-10, 0, 0).head(-38, 0).arms(-35, 78).legs(0, 0, 6),
                k(48).body(-14, 0, 0).head(-42, 0).arms(-42, 86).legs(0, 0, 6),
                k(56).body(10, 0, 0).head(-6, 0).arms(-12, 32),
                k(64)});
        TRACKS.put(MutantAnim.REVERT, new Key[]{
                k(0),
                k(10).body(32, 0, 0).head(18, 0).arms(-14, 44).dy(1),
                k(22).body(48, 0, 0).head(22, 0).arms(12, 22).dy(2.5f).legs(-10, -10, 5),
                k(34).body(24, 0, 0).arms(4, 18),
                k(44)});
        TRACKS.put(MutantAnim.SUPER_JUMP, new Key[]{
                k(0),
                k(8).body(48, 0, 0).head(-10, 0).arms(72, 12).dy(5).legs(-42, -42, 10),
                k(10).body(-6, 0, 0).head(-8, 0).arms(-150, 18).dy(-1).legs(14, 14, 2),
                k(18).body(-10, 0, 0).arms(-172, 24).legs(18, 10, 3),
                k(26).body(8, 0, 0).arms(-70, 46)});
        Key smashHold = k(25).body(58, 0, 0).head(-36, 0).rArm(-18, 0, 6).lArm(-20, 0, -20).dy(4.5f).legs(-18, -18, 4);
        TRACKS.put(MutantAnim.GROUND_SMASH, new Key[]{
                k(0),
                k(10).body(28, 0, 0).head(-8, 0).rArm(-110, 0, 12).lArm(-25, 0, -18),
                k(18).body(-18, 0, 0).head(-14, 0).rArm(-176, 0, 6).lArm(-30, 0, -24),
                k(22).body(-20, 0, 0).head(-14, 0).rArm(-179, 0, 6).lArm(-30, 0, -24),
                smashHold, smashHold.at(36), k(46)});
        Key dHold = k(28).body(62, 0, 0).head(-40, 0).arms(-12, 16).dy(5).legs(-20, -20, 6);
        TRACKS.put(MutantAnim.DOUBLE_SMASH, new Key[]{
                k(0),
                k(12).body(-20, 0, 0).head(-16, 0).arms(-172, 26),
                k(24).body(-24, 0, 0).head(-16, 0).arms(-178, 22),
                dHold, dHold.at(40), k(50)});
        TRACKS.put(MutantAnim.SHOCKWAVE, new Key[]{
                k(0),
                k(8).body(22, -40, 0).head(0, 25).rArm(78, 0, 18).lArm(-45, 0, -12).dy(1).legs(10, -14, 5),
                k(13).body(42, 42, 0).head(8, -20).rArm(-96, 0, 4).lArm(20, 0, -24).dy(2.5f).legs(-18, 16, 6),
                k(20).body(40, 56, 0).head(8, -24).rArm(-104, 0, 4).lArm(20, 0, -24).dy(2.5f).legs(-18, 16, 6),
                k(34)});
        Key[] pr = {
                k(0),
                k(4).body(20, -28, 0).rArm(52, 0, 14).lArm(-40, 0, -10),
                k(7).body(34, 36, 0).rArm(-92, 0, 4).lArm(10, 0, -18).dy(1.5f),
                k(10).body(32, 44, 0).rArm(-100, 0, 4).lArm(10, 0, -18).dy(1.5f),
                k(14)};
        TRACKS.put(MutantAnim.PUNCH_RIGHT, pr);
        Key[] pl = new Key[pr.length];
        for (int i = 0; i < pr.length; i++) pl[i] = pr[i].mirrored();
        TRACKS.put(MutantAnim.PUNCH_LEFT, pl);
        Key holdA = k(0).body(18, 0, 0).head(-12, 0).arms(-90, -8);
        TRACKS.put(MutantAnim.GRAB_REACH, new Key[]{
                k(0),
                k(6).body(26, 0, 0).head(-6, 0).rArm(-84, -4, 10).lArm(-20, 0, -16),
                k(14).body(18, 0, 0).head(-12, 0).arms(-90, -8)});
        TRACKS.put(MutantAnim.GRAB_HOLD, new Key[]{
                holdA, k(10).body(16, 0, 0).head(-12, 0).arms(-95, -8), holdA.at(20)});
        Key tHold = k(9).body(54, 0, 0).head(-24, 0).arms(-58, 6).dy(3).legs(-16, -16, 5);
        TRACKS.put(MutantAnim.THROW, new Key[]{
                holdA.at(0),
                k(5).body(-12, 0, 0).head(-18, 0).arms(-162, 4),
                tHold, tHold.at(14), k(20)});
        TRACKS.put(MutantAnim.ROAR, new Key[]{
                k(0),
                k(10).body(26, 0, 0).head(14, 0).arms(6, 22).dy(1.5f),
                k(20).body(-22, 0, 0).head(-46, 0).arms(-34, 72).legs(0, 0, 6),
                k(40).body(-24, 0, 0).head(-48, 0).arms(-38, 76).legs(0, 0, 6),
                k(48).body(2, 0, 0).head(-8, 0).arms(-10, 32),
                k(56)});
        Key land = k(0).body(40, 0, 0).arms(26, 26).dy(4).legs(-28, -28, 8);
        TRACKS.put(MutantAnim.LANDING, new Key[]{land, land.at(4), k(12)});
        TRACKS.put(MutantAnim.HURT, new Key[]{k(0), k(2).body(-22, 0, 6).head(-14, 0).arms(-18, 40), k(8)});
        Key vic = k(30).body(-14, 0, 0).head(-26, 0).arms(-172, 34);
        TRACKS.put(MutantAnim.VICTORY, new Key[]{
                k(0),
                k(10).body(-14, 0, 0).head(-26, 0).arms(-172, 36),
                k(20).body(-22, 0, 0).head(-30, 0).arms(-160, 52),
                vic, vic.at(40), k(48)});
    }

    private static void sample(MutantAnim a, float t, float[] out) {
        Key[] ks = TRACKS.get(a);
        if (a.loop) t = t % a.duration;
        if (t <= ks[0].t) { System.arraycopy(ks[0].p, 0, out, 0, N); return; }
        for (int i = 1; i < ks.length; i++) {
            if (t <= ks[i].t) {
                float u = (t - ks[i - 1].t) / (ks[i].t - ks[i - 1].t);
                u = u * u * (3f - 2f * u);
                for (int j = 0; j < N; j++) out[j] = ks[i - 1].p[j] + (ks[i].p[j] - ks[i - 1].p[j]) * u;
                return;
            }
        }
        System.arraycopy(ks[ks.length - 1].p, 0, out, 0, N);
    }

    private static float weight(MutantAnim a, float t) {
        float in = a.blendIn <= 0 ? 1f : t / a.blendIn;
        float out = (a.loop || a.blendOut <= 0) ? 1f : (a.duration - t) / a.blendOut;
        return MutantAnim.smooth(Math.min(in, out));
    }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    // ------------------------------------------------------------------ application to the model

    public static void reset(ModelPart head, ModelPart body, ModelPart ra, ModelPart la, ModelPart rl, ModelPart ll) {
        if (head.xScale == 1f && body.xScale == 1f && ra.xScale == 1f && rl.xScale == 1f && body.yScale == 1f) return;
        for (ModelPart m : new ModelPart[]{head, body, ra, la, rl, ll}) { m.xScale = 1f; m.yScale = 1f; m.zScale = 1f; }
    }

    private static void lean(ModelPart part, float x, float y, float hip, float sin, float cos) {
        float u = hip - y;
        part.originX = x;
        part.originY = hip - u * cos;
        part.originZ = -u * sin;
    }

    public static void apply(MutantView v, BipedEntityRenderState st, ModelPart head, ModelPart body,
                             ModelPart ra, ModelPart la, ModelPart rl, ModelPart ll) {
        final float f = v.factor;

        // 1) proportions: wide torso/shoulders, big thick arms, thick legs, slightly oversized head
        float bx = 1f + .45f * f, by = 1f + .10f * f, bz = 1f + .30f * f;
        float ax = 1f + .55f * f, ay = 1f + .30f * f;
        float lx = 1f + .30f * f, lz = 1f + .30f * f, hs = 1f + .12f * f;
        head.xScale = head.yScale = head.zScale = hs;
        body.xScale = bx; body.yScale = by; body.zScale = bz;
        ra.xScale = la.xScale = ax; ra.yScale = la.yScale = ay; ra.zScale = la.zScale = ax;
        rl.xScale = ll.xScale = lx; rl.yScale = ll.yScale = 1f; rl.zScale = ll.zScale = lz;

        // 2) base movement layer (on top of vanilla limb swing)
        // walking strength/phase are read from the vanilla leg swing (avoids version-specific render-state field names)
        float amp = Math.min(1f, Math.max(Math.abs(rl.pitch), Math.abs(ll.pitch)) / 1.0f);
        float breathe = (float) Math.sin(st.age * 0.09f);
        float step = Math.max(-1f, Math.min(1f, rl.pitch / 1.4f));
        float[] P = BUF;
        P[BX] = 0.28f * f + 0.03f * f * breathe + f * amp * (v.sprinting ? 0.30f : 0.10f) + (v.sneaking ? 0.25f * f : 0f);
        P[BY] = body.yaw;
        P[BZ] = step * amp * 0.08f * f;
        P[HX] = 0; P[HY] = 0;
        float out = (0.24f + 0.04f * breathe + 0.08f * amp) * f;
        P[RAX] = lerp(ra.pitch, ra.pitch * 0.7f - 0.10f, f); P[RAY] = ra.yaw; P[RAZ] = ra.roll * (1f - 0.5f * f) + out;
        P[LAX] = lerp(la.pitch, la.pitch * 0.7f - 0.10f, f); P[LAY] = la.yaw; P[LAZ] = la.roll * (1f - 0.5f * f) - out;
        P[RLX] = rl.pitch * (1f - 0.15f * f); P[RLZ] = 0.05f * f;
        P[LLX] = ll.pitch * (1f - 0.15f * f); P[LLZ] = -0.05f * f;
        P[DY] = (v.sneaking ? 1.5f * f : 0f) - Math.abs(step) * amp * 0.5f * f;

        if (v.airborne && f > 0.5f) {                      // jumping (arms up) -> falling (arms out)
            float u = (Math.max(-1f, Math.min(1f, v.vy * 3f)) + 1f) * 0.5f;
            float pitch = lerp(-0.35f, -1.3f, u), o = lerp(1.1f, 0.45f, u);
            P[RAX] = P[LAX] = pitch; P[RAY] = P[LAY] = 0;
            P[RAZ] = o; P[LAZ] = -o;
            P[RLX] = lerp(0.25f, -0.5f, u); P[LLX] = lerp(0.35f, -0.2f, u);
            P[BX] = lerp(0.10f, 0.25f, u);
        }

        // 3) keyframed animation blended over the base with smooth in/out weights
        if (v.anim != null) {
            float w = weight(v.anim, v.animTime);
            if (w > 0f) {
                sample(v.anim, v.animTime, SAMPLE);
                for (int i = 0; i < N; i++) P[i] += (SAMPLE[i] - P[i]) * w;
                if (v.anim == MutantAnim.ROAR && v.animTime > 20 && v.animTime < 44)
                    P[BZ] += (float) Math.sin(v.animTime * 2.3f) * 0.03f * w;        // roar tremble
            }
        }

        // 4) pivots: hips fixed at ground, upper body (neck, head, shoulders) leans around the hips
        float hipY = 12f + P[DY];
        float neckY = hipY - 12f * by;
        float sin = (float) Math.sin(P[BX]), cos = (float) Math.cos(P[BX]);
        float armX = 4f * bx + ax;
        lean(head, 0f, neckY, hipY, sin, cos);
        lean(body, 0f, neckY, hipY, sin, cos);
        lean(ra, -armX, neckY + 2.2f * ay, hipY, sin, cos);
        lean(la, armX, neckY + 2.2f * ay, hipY, sin, cos);
        float legX = 2f * lx + 0.05f;
        rl.originX = -legX; ll.originX = legX;
        rl.originY = ll.originY = hipY;
        rl.originZ = ll.originZ = 0.1f;

        // 5) rotations
        body.pitch = P[BX]; body.yaw = P[BY]; body.roll = P[BZ];
        head.pitch += P[HX] + 0.3f * P[BX];
        head.yaw += P[HY];
        ra.pitch = P[RAX]; ra.yaw = P[RAY]; ra.roll = P[RAZ];
        la.pitch = P[LAX]; la.yaw = P[LAY]; la.roll = P[LAZ];
        rl.pitch = P[RLX]; rl.roll = P[RLZ];
        ll.pitch = P[LLX]; ll.roll = P[LLZ];
    }
}
