package com.pixy.mutant.client;

import com.pixy.mutant.MutantAnim;
import com.pixy.mutant.MutantState;
import com.pixy.mutant.Net;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Client mirror of server state. The server only sends changes; the client advances animation time itself. */
public final class ClientMutantData {
    public static final class Entry {
        public MutantState state = MutantState.NORMAL;
        public MutantAnim anim;
        public float startTick;
    }

    public static final Map<UUID, Entry> MAP = new HashMap<>();
    public static final int[] CD_REMAIN = new int[6], CD_MAX = new int[6];
    public static long tick;

    public static void apply(Net.SyncS2C s) {
        MutantState st = MutantState.byOrdinal(s.state());
        MutantAnim an = MutantAnim.byOrdinal(s.anim() - 1);
        if (st == MutantState.NORMAL && an == null) { MAP.remove(s.player()); return; }
        Entry e = MAP.computeIfAbsent(s.player(), k -> new Entry());
        e.state = st;
        e.anim = an;
        e.startTick = tick - s.tick();
    }

    public static void cooldown(Net.CooldownS2C c) {
        if (c.ability() >= 0 && c.ability() < CD_REMAIN.length) { CD_REMAIN[c.ability()] = c.remaining(); CD_MAX[c.ability()] = c.max(); }
    }

    public static void clientTick(MinecraftClient mc) {
        tick++;
        for (int i = 0; i < CD_REMAIN.length; i++) if (CD_REMAIN[i] > 0) CD_REMAIN[i]--;
        if (mc.world == null) { MAP.clear(); return; }
        if (tick % 200 == 0) MAP.keySet().removeIf(id -> mc.world.getPlayerByUuid(id) == null);   // server re-syncs on tracking start
    }

    public static void clear() {
        MAP.clear();
        java.util.Arrays.fill(CD_REMAIN, 0);
    }

    public static void fill(AbstractClientPlayerEntity p, float tickDelta, MutantView v) {
        v.reset();
        Entry e = MAP.get(p.getUuid());
        if (e == null) return;
        float at = (tick + tickDelta) - e.startTick;
        switch (e.state) {
            case NORMAL -> v.factor = 0f;
            case TRANSFORMING -> v.factor = MutantAnim.growth(MutantAnim.TRANSFORM, at);
            case REVERTING -> v.factor = MutantAnim.growth(MutantAnim.REVERT, at);
            default -> v.factor = 1f;
        }
        if (e.anim != null && (e.anim.loop || at <= e.anim.duration)) { v.anim = e.anim; v.animTime = at; }
        v.sprinting = p.isSprinting();
        v.airborne = !p.isOnGround() && !p.isTouchingWater();
        v.vy = (float) p.getVelocity().y;
        v.sneaking = p.isSneaking();
    }
}
