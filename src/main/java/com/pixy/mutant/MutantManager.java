package com.pixy.mutant;

import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttribute;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Authoritative server-side state machine + ability gameplay.
 * Hitbox/camera/model size are driven by the vanilla SCALE attribute, so physics, collision and camera stay in sync.
 */
public final class MutantManager {
    private static final Map<UUID, MutantData> DATA = new HashMap<>();
    private static final List<Fx.Task> TASKS = new ArrayList<>();

    private static final Identifier ID_SCALE = PixyMutantPlayer.id("scale");
    private static final Identifier ID_BREACH = PixyMutantPlayer.id("block_reach");
    private static final Identifier ID_EREACH = PixyMutantPlayer.id("entity_reach");
    private static final Identifier ID_STEP = PixyMutantPlayer.id("step_height");
    private static final Identifier ID_DMG = PixyMutantPlayer.id("attack_damage");
    private static final Identifier ID_KB = PixyMutantPlayer.id("attack_knockback");
    private static final Identifier ID_JUMP = PixyMutantPlayer.id("jump_strength");

    private MutantManager() {}

    private static MutantConfig cfg() { return MutantConfig.get(); }
    private static Vec3d pos(Entity e) { return new Vec3d(e.getX(), e.getY(), e.getZ()); }
    private static ServerWorld world(ServerPlayerEntity p) { return (ServerWorld) p.getEntityWorld(); }
    private static void msg(ServerPlayerEntity p, String s) { p.sendMessage(Text.literal(s), true); }
    private static Vec3d horizontal(Vec3d v) {
        double l = Math.sqrt(v.x * v.x + v.z * v.z);
        return l < 1e-4 ? new Vec3d(0, 0, 1) : new Vec3d(v.x / l, 0, v.z / l);
    }

    static MutantData data(ServerPlayerEntity p) { return DATA.computeIfAbsent(p.getUuid(), k -> new MutantData()); }

    // =================================================================== requests

    public static void request(ServerPlayerEntity p, int abilityIndex) {
        Ability a = Ability.byIndex(abilityIndex);
        if (a == null || !p.isAlive() || p.isSpectator()) return;
        MutantData d = data(p);
        if (d.inputLock > 0) return;               // prevents accidental repeated activation
        d.inputLock = 4;
        MutantConfig c = cfg();
        if (!a.enabled(c)) { msg(p, "That ability is disabled in the config."); return; }

        if (a == Ability.TRANSFORM) { toggle(p, d); return; }
        if (a == Ability.GRAB_THROW && d.state == MutantState.GRABBING && d.holding) { startThrow(p, d); return; }
        if (d.state != MutantState.MUTATED) return;               // abilities never override another animation
        if (d.cd[a.ordinal()] > 0) return;

        ServerWorld w = world(p);
        switch (a) {
            case SUPER_JUMP -> {
                if (!p.isOnGround()) return;
                setCd(p, d, a);
                begin(p, d, MutantState.ATTACKING, MutantAnim.SUPER_JUMP);
            }
            case GROUND_SMASH -> {
                setCd(p, d, a);
                begin(p, d, MutantState.ATTACKING, p.isSneaking() ? MutantAnim.DOUBLE_SMASH : MutantAnim.GROUND_SMASH);
            }
            case SHOCKWAVE -> { setCd(p, d, a); begin(p, d, MutantState.ATTACKING, MutantAnim.SHOCKWAVE); }
            case ROAR -> { setCd(p, d, a); begin(p, d, MutantState.ATTACKING, MutantAnim.ROAR); }
            case GRAB_THROW -> {
                LivingEntity t = findGrabTarget(p, w);
                if (t == null) { msg(p, "Nothing to grab in reach."); return; }
                d.grabbed = t.getUuid();
                d.holding = false;
                begin(p, d, MutantState.GRABBING, MutantAnim.GRAB_REACH);
            }
            default -> {}
        }
    }

    private static void toggle(ServerPlayerEntity p, MutantData d) {
        if (d.state == MutantState.NORMAL) {
            if (p.hasVehicle() || p.isSleeping()) { msg(p, "You can't transform right now."); return; }
            if (!hasRoom(p, cfg().modelScale)) { msg(p, "Not enough open space to transform (needs a wide, tall gap)."); return; }
            d.progress = 0; d.stall = 0;
            begin(p, d, MutantState.TRANSFORMING, MutantAnim.TRANSFORM);
            Fx.sound(world(p), pos(p), ModSounds.TRANSFORM_START, 1.4f, 0.8f);
        } else if (d.state == MutantState.MUTATED || d.state == MutantState.GRABBING) {
            releaseGrab(d);
            ServerWorld w = world(p);
            removeExtras(p);
            begin(p, d, MutantState.REVERTING, MutantAnim.REVERT);
            Fx.sound(w, pos(p), ModSounds.REVERSE_TRANSFORM, 1.3f, 0.9f);
        }
    }

    private static boolean hasRoom(ServerPlayerEntity p, double scale) {
        EntityDimensions dim = EntityDimensions.changing(0.6f * (float) scale, 1.8f * (float) scale);
        Box b = dim.getBoxAt(p.getX(), p.getY(), p.getZ());
        return p.getEntityWorld().isSpaceEmpty(p, b);
    }

    private static void setCd(ServerPlayerEntity p, MutantData d, Ability a) {
        int cd = a.cooldown(cfg());
        d.cd[a.ordinal()] = cd;
        ServerPlayNetworking.send(p, new Net.CooldownS2C(a.ordinal(), cd, cd));
    }

    // =================================================================== state helpers

    private static void begin(ServerPlayerEntity p, MutantData d, MutantState s, MutantAnim a) {
        d.state = s; d.anim = a; d.animTick = 0;
        sync(p, d);
    }

    private static void finish(ServerPlayerEntity p, MutantData d) { begin(p, d, MutantState.MUTATED, null); }

    private static void cosmetic(ServerPlayerEntity p, MutantData d, MutantAnim a) {
        if (d.state != MutantState.MUTATED || d.anim != null) return;
        d.anim = a; d.animTick = 0;
        sync(p, d);
    }

    private static void sync(ServerPlayerEntity p, MutantData d) {
        Net.SyncS2C pl = new Net.SyncS2C(p.getUuid(), d.state.ordinal(), d.anim == null ? 0 : d.anim.ordinal() + 1, d.animTick);
        ServerPlayNetworking.send(p, pl);
        for (ServerPlayerEntity o : PlayerLookup.tracking(p)) ServerPlayNetworking.send(o, pl);
    }

    // =================================================================== attributes

    private static void mod(ServerPlayerEntity p, RegistryEntry<EntityAttribute> attr, Identifier id, double v, EntityAttributeModifier.Operation op) {
        EntityAttributeInstance inst = p.getAttributeInstance(attr);
        if (inst == null) return;
        inst.removeModifier(id);
        if (v != 0) inst.addTemporaryModifier(new EntityAttributeModifier(id, v, op));   // temporary = never saved to disk
    }

    private static void applyScale(ServerPlayerEntity p, float prog) {
        mod(p, EntityAttributes.SCALE, ID_SCALE, (cfg().modelScale - 1f) * prog, EntityAttributeModifier.Operation.ADD_VALUE);
    }

    private static void applyExtras(ServerPlayerEntity p) {
        float s = cfg().modelScale - 1f;
        EntityAttributeModifier.Operation add = EntityAttributeModifier.Operation.ADD_VALUE;
        mod(p, EntityAttributes.BLOCK_INTERACTION_RANGE, ID_BREACH, 1.1 * s, add);
        mod(p, EntityAttributes.ENTITY_INTERACTION_RANGE, ID_EREACH, 0.9 * s, add);
        mod(p, EntityAttributes.STEP_HEIGHT, ID_STEP, 0.5, add);       // step up full blocks
        mod(p, EntityAttributes.JUMP_STRENGTH, ID_JUMP, 0.1, add);
        mod(p, EntityAttributes.ATTACK_DAMAGE, ID_DMG, cfg().punchDamage * 0.4, add);
        mod(p, EntityAttributes.ATTACK_KNOCKBACK, ID_KB, 1.0, add);
    }

    private static void removeExtras(ServerPlayerEntity p) {
        EntityAttributeModifier.Operation add = EntityAttributeModifier.Operation.ADD_VALUE;
        mod(p, EntityAttributes.BLOCK_INTERACTION_RANGE, ID_BREACH, 0, add);
        mod(p, EntityAttributes.ENTITY_INTERACTION_RANGE, ID_EREACH, 0, add);
        mod(p, EntityAttributes.STEP_HEIGHT, ID_STEP, 0, add);
        mod(p, EntityAttributes.JUMP_STRENGTH, ID_JUMP, 0, add);
        mod(p, EntityAttributes.ATTACK_DAMAGE, ID_DMG, 0, add);
        mod(p, EntityAttributes.ATTACK_KNOCKBACK, ID_KB, 0, add);
    }

    private static void clearAttributes(ServerPlayerEntity p) {
        removeExtras(p);
        mod(p, EntityAttributes.SCALE, ID_SCALE, 0, EntityAttributeModifier.Operation.ADD_VALUE);
    }

    // =================================================================== tick

    public static void tick(MinecraftServer server) {
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            MutantData d = DATA.get(p.getUuid());
            if (d == null) continue;
            if (!p.isAlive()) continue;
            tickPlayer(p, d);
        }
        for (int i = TASKS.size() - 1; i >= 0; i--) {
            Fx.Task t = TASKS.get(i);
            boolean done;
            try { done = t.tick(); } catch (Throwable ex) { PixyMutantPlayer.LOGGER.warn("Effect task failed", ex); t.abort(); done = true; }
            if (done) TASKS.remove(i);
        }
    }

    private static void tickPlayer(ServerPlayerEntity p, MutantData d) {
        for (int i = 0; i < d.cd.length; i++) if (d.cd[i] > 0) d.cd[i]--;
        if (d.inputLock > 0) d.inputLock--;
        if (d.state == MutantState.NORMAL) return;
        ServerWorld w = world(p);
        switch (d.state) {
            case TRANSFORMING -> tickTransform(p, d, w);
            case REVERTING -> tickRevert(p, d, w);
            default -> {
                tickAnim(p, d, w);
                if (d.state == MutantState.GRABBING || d.state == MutantState.THROWING) tickGrab(p, d, w);
                passive(p, d, w);
            }
        }
    }

    private static void tickTransform(ServerPlayerEntity p, MutantData d, ServerWorld w) {
        int next = d.animTick + 1;
        float prog = MutantAnim.growth(MutantAnim.TRANSFORM, next);
        if (prog > d.progress + 1e-4f && !hasRoom(p, 1.0 + (cfg().modelScale - 1f) * prog)) {
            if (++d.stall > 60) {                 // no room for too long: abort safely
                msg(p, "Transformation cancelled: not enough space.");
                clearAttributes(p);
                d.progress = 0;
                begin(p, d, MutantState.NORMAL, null);
            }
            return;
        }
        d.animTick = next;
        d.progress = prog;
        applyScale(p, prog);
        Vec3d at = pos(p);
        if (next >= 8 && next <= 56 && next % 2 == 0) Fx.aura(w, p);
        if (next >= 10 && next <= 50 && next % 6 == 0) {
            BlockState g = Fx.ground(w, p.getBlockPos());
            Fx.debris(w, g, at, Fx.count(10), 1.0 * p.getScale());
            Fx.burst(w, ParticleTypes.POOF, at.add(0, 0.2, 0), Fx.count(6), 0.8 * p.getScale(), 0.03);
            Fx.shake(w, at, 0.35f, 6);
        }
        if (next == 28) {
            Fx.sound(w, at, ModSounds.ROAR, 1.5f, 0.7f);
            Fx.shake(w, at, 1.0f, 20);
            ring(new Fx.Ring(w, at, 6f, 12, p.getUuid(), Fx.ground(w, p.getBlockPos()), Fx.Kind.ROAR, 0, Math.PI));
        }
        if (next >= MutantAnim.TRANSFORM.duration) {
            d.progress = 1f;
            applyScale(p, 1f);
            applyExtras(p);
            Fx.sound(w, at, ModSounds.TRANSFORM_COMPLETE, 1.4f, 0.9f);
            Fx.shake(w, at, 0.8f, 12);
            ring(new Fx.Ring(w, at, 7f, 10, p.getUuid(), Fx.ground(w, p.getBlockPos()), Fx.Kind.DUST, 0, Math.PI));
            finish(p, d);
        }
    }

    private static void tickRevert(ServerPlayerEntity p, MutantData d, ServerWorld w) {
        d.animTick++;
        d.progress = MutantAnim.growth(MutantAnim.REVERT, d.animTick);
        applyScale(p, d.progress);
        Vec3d at = pos(p);
        if (d.animTick % 4 == 0 && d.animTick < 36) Fx.aura(w, p);
        if (d.animTick >= MutantAnim.REVERT.duration) {
            clearAttributes(p);
            d.progress = 0;
            Fx.burst(w, ParticleTypes.POOF, at.add(0, 0.3, 0), Fx.count(14), 0.6, 0.05);
            begin(p, d, MutantState.NORMAL, null);
        }
    }

    // ------------------------------------------------------------------- animation events

    private static void tickAnim(ServerPlayerEntity p, MutantData d, ServerWorld w) {
        if (d.anim == null) return;
        d.animTick++;
        int t = d.animTick;
        switch (d.anim) {
            case SUPER_JUMP -> { if (t == 9) launch(p, d, w); }
            case GROUND_SMASH -> { if (t == 25) groundSmash(p, w, false); }
            case DOUBLE_SMASH -> { if (t == 28) groundSmash(p, w, true); }
            case SHOCKWAVE -> { if (t == 13) shockwave(p, w); }
            case ROAR -> { if (t == 20) roar(p, w); }
            case GRAB_REACH -> { if (t == 8) attach(p, d, w); }
            case THROW -> { if (t == 9) release(p, d, w); }
            case PUNCH_RIGHT, PUNCH_LEFT -> { if (t == 7) punchFx(p, w); }
            case VICTORY -> { if (t == 10) Fx.sound(w, pos(p), ModSounds.ROAR, 0.8f, 1.0f); }
            default -> {}
        }
        if (d.state == MutantState.GRABBING && d.anim == MutantAnim.GRAB_REACH && d.animTick >= d.anim.duration) {
            if (d.holding) { begin(p, d, MutantState.GRABBING, MutantAnim.GRAB_HOLD); }
            else { releaseGrab(d); finish(p, d); }
            return;
        }
        if (!d.anim.loop && d.animTick >= d.anim.duration && d.state != MutantState.GRABBING) finish(p, d);
    }

    // ------------------------------------------------------------------- passive: landing, footsteps, breathing

    private static void passive(ServerPlayerEntity p, MutantData d, ServerWorld w) {
        boolean ground = p.isOnGround() || p.isTouchingWater() || p.isInLava() || p.isClimbing();
        if (!ground) {
            d.airborne = true;
            d.maxFall = Math.max(d.maxFall, (float) p.fallDistance);
        } else if (d.airborne) {
            d.airborne = false;
            float f = d.maxFall;
            d.maxFall = 0;
            if (f >= 3f && !p.isTouchingWater()) landing(p, d, w, f);
        }

        double dx = p.getX() - d.lastX, dz = p.getZ() - d.lastZ;
        d.lastX = p.getX(); d.lastZ = p.getZ();
        double moved = Math.sqrt(dx * dx + dz * dz);
        if (moved < 4.0 && p.isOnGround() && !p.isSneaking()) {
            d.stepAcc += moved;
            if (d.stepAcc >= 1.3 * p.getScale()) {
                d.stepAcc = 0;
                Vec3d at = pos(p);
                Fx.sound(w, at, ModSounds.HEAVY_STEP, 0.8f, 0.85f + w.random.nextFloat() * 0.2f);
                Fx.debris(w, Fx.ground(w, p.getBlockPos()), at, Fx.count(4), 0.5);
                Fx.shake(w, at, 0.12f, 4);
            }
        }
        if (--d.breath <= 0) {
            d.breath = 100 + w.random.nextInt(80);
            if (d.state == MutantState.MUTATED && d.anim == null && moved < 0.05)
                Fx.sound(w, pos(p), ModSounds.IDLE_BREATH, 0.5f, 0.9f);
        }
    }

    private static void landing(ServerPlayerEntity p, MutantData d, ServerWorld w, float fall) {
        Vec3d at = pos(p);
        float k = Math.min(1f, fall / 20f);
        BlockState g = Fx.ground(w, p.getBlockPos());
        Fx.sound(w, at, ModSounds.LANDING, 0.8f + k, 0.8f);
        Fx.debris(w, g, at, Fx.count((int) (12 + 24 * k)), 1.0);
        Fx.burst(w, ParticleTypes.POOF, at.add(0, 0.2, 0), Fx.count(8), 0.9, 0.04);
        ring(new Fx.Ring(w, at, 2.5f + 3.5f * k, 8, p.getUuid(), g, Fx.Kind.DUST, 0, Math.PI));
        Fx.shake(w, at, 0.5f + 1.0f * k, 10);
        cosmetic(p, d, MutantAnim.LANDING);
    }

    // =================================================================== abilities

    private static void launch(ServerPlayerEntity p, MutantData d, ServerWorld w) {
        Vec3d h = horizontal(p.getRotationVec(1f));
        p.setVelocity(h.x * 0.35, cfg().jumpStrength, h.z * 0.35);
        p.velocityModified = true;
        p.fallDistance = 0;
        d.airborne = true;
        d.maxFall = 0;
        Vec3d at = pos(p);
        Fx.sound(w, at, ModSounds.SUPER_JUMP, 1.3f, 0.9f);
        BlockState g = Fx.ground(w, p.getBlockPos());
        Fx.debris(w, g, at, Fx.count(24), 1.0);
        Fx.burst(w, ParticleTypes.POOF, at.add(0, 0.2, 0), Fx.count(14), 1.0, 0.06);
        ring(new Fx.Ring(w, at, 4f, 8, p.getUuid(), g, Fx.Kind.DUST, 0, Math.PI));
    }

    private static void groundSmash(ServerPlayerEntity p, ServerWorld w, boolean dbl) {
        MutantConfig c = cfg();
        float s = p.getScale();
        Vec3d ctr = pos(p).add(horizontal(p.getRotationVec(1f)).multiply(1.5 * s));
        float r = c.groundSmashRadius * (dbl ? 1.35f : 1f);
        BlockState g = Fx.ground(w, BlockPos.ofFloored(ctr));
        UUID id = p.getUuid();

        Fx.sound(w, ctr, ModSounds.GROUND_SMASH, 1.6f, dbl ? 0.7f : 0.85f);
        Fx.shake(w, ctr, dbl ? 1.5f : 1.1f, 16);
        Fx.burst(w, ParticleTypes.EXPLOSION, ctr.add(0, 0.4, 0), 1, 0, 0);          // impact flash
        Fx.debris(w, g, ctr, Fx.count(40), 1.4);
        ring(new Fx.Ring(w, ctr, r, 10, id, g, Fx.Kind.DUST, 0, Math.PI));
        ring(new Fx.Cracks(w, id, ctr, r, c.pillarDurationTicks));
        List<Fx.Task> out = new ArrayList<>();
        Fx.pillars(w, id, ctr, r, c.pillarDurationTicks, c.maxPillars, out);
        TASKS.addAll(out);

        for (LivingEntity e : Fx.nearby(p, w, ctr, r)) {
            double dist = Math.sqrt(e.squaredDistanceTo(ctr.x, ctr.y, ctr.z));
            float dmg = c.groundSmashDamage * (float) (1.0 - 0.6 * dist / r);
            e.damage(w, w.getDamageSources().playerAttack(p), dmg);
            Fx.push(e, ctr, c.knockbackStrength * (1.0 - 0.5 * dist / r), 0.55);
        }
    }

    private static void shockwave(ServerPlayerEntity p, ServerWorld w) {
        MutantConfig c = cfg();
        float s = p.getScale();
        Vec3d fwd = horizontal(p.getRotationVec(1f));
        Vec3d origin = pos(p).add(fwd.multiply(1.2 * s));
        Vec3d eye = pos(p);
        double range = c.shockwaveRange;
        BlockState g = Fx.ground(w, p.getBlockPos());
        double base = Math.atan2(fwd.z, fwd.x);

        Fx.sound(w, origin, ModSounds.SHOCKWAVE_PUNCH, 1.5f, 0.8f);
        Fx.burst(w, ParticleTypes.EXPLOSION, origin.add(fwd.multiply(1.0)).add(0, p.getHeight() * 0.55, 0), 1, 0, 0);
        Fx.shake(w, origin, 1.0f, 12);
        Fx.debris(w, g, origin.add(fwd.multiply(2)), Fx.count(24), 1.0);
        ring(new Fx.Ring(w, origin, (float) range, 10, p.getUuid(), g, Fx.Kind.SHOCK, base, 0.9));

        for (LivingEntity e : Fx.nearby(p, w, origin, range)) {      // directional: only a forward cone is hit
            Vec3d to = horizontal(pos(e).subtract(eye));
            if (to.x * fwd.x + to.z * fwd.z < 0.55) continue;
            e.damage(w, w.getDamageSources().playerAttack(p), c.punchDamage);
            Fx.push(e, eye, c.knockbackStrength * 1.3, 0.4);
        }
    }

    private static void roar(ServerPlayerEntity p, ServerWorld w) {
        MutantConfig c = cfg();
        Vec3d at = pos(p);
        Fx.sound(w, at, ModSounds.ROAR, 1.8f, 0.8f);
        Fx.shake(w, at, 0.9f, 22);
        Fx.aura(w, p);
        Fx.burst(w, ParticleTypes.POOF, at.add(0, 0.3, 0), Fx.count(16), 1.2, 0.05);
        ring(new Fx.Ring(w, at, c.roarRange, 14, p.getUuid(), null, Fx.Kind.ROAR, 0, Math.PI));
        for (LivingEntity e : Fx.nearby(p, w, at, c.roarRange)) {
            if (c.roarDamage > 0) e.damage(w, w.getDamageSources().playerAttack(p), c.roarDamage);
            Fx.push(e, at, c.roarKnockback, 0.25);
        }
    }

    private static void punchFx(ServerPlayerEntity p, ServerWorld w) {
        Vec3d at = pos(p).add(horizontal(p.getRotationVec(1f)).multiply(1.6 * p.getScale())).add(0, p.getHeight() * 0.5, 0);
        Fx.burst(w, ParticleTypes.CRIT, at, Fx.count(6), 0.4, 0.2);
    }

    // ------------------------------------------------------------------- grab & throw

    private static boolean grabbable(ServerPlayerEntity p, LivingEntity e) {
        return Fx.eligible(p, e) && e.getMaxHealth() <= cfg().grabMaxHealth;
    }

    private static LivingEntity findGrabTarget(ServerPlayerEntity p, ServerWorld w) {
        Vec3d eye = p.getEyePos(), look = p.getRotationVec(1f);
        double range = cfg().grabRange * Math.max(1f, p.getScale() * 0.6f);
        Box box = p.getBoundingBox().stretch(look.multiply(range)).expand(1.5);
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, box, e -> grabbable(p, e))) {
            Vec3d to = new Vec3d(e.getX(), e.getY() + e.getHeight() * 0.5, e.getZ()).subtract(eye);
            double dist = to.length();
            if (dist > range || dist < 1e-3 || to.normalize().dotProduct(look) < 0.6) continue;
            if (dist < bestD) { bestD = dist; best = e; }
        }
        return best;
    }

    private static LivingEntity resolve(ServerWorld w, UUID id) {
        Entity e = id == null ? null : w.getEntity(id);
        return e instanceof LivingEntity le && le.isAlive() ? le : null;
    }

    private static void attach(ServerPlayerEntity p, MutantData d, ServerWorld w) {
        LivingEntity t = resolve(w, d.grabbed);
        if (t == null || !grabbable(p, t) || t.distanceTo(p) > cfg().grabRange * 1.5 * Math.max(1f, p.getScale() * 0.6f)) { d.grabbed = null; d.holding = false; return; }
        d.holding = true;
        d.grabTicks = cfg().grabDurationTicks;
        Fx.sound(w, pos(t), ModSounds.GRAB, 1.2f, 0.8f);
        Fx.burst(w, ParticleTypes.CRIT, pos(t).add(0, t.getHeight() * 0.5, 0), Fx.count(10), 0.4, 0.2);
    }

    private static void tickGrab(ServerPlayerEntity p, MutantData d, ServerWorld w) {
        if (!d.holding) return;
        LivingEntity t = resolve(w, d.grabbed);
        if (t == null || t.distanceTo(p) > cfg().grabRange * 4) {      // target died / left: release safely
            releaseGrab(d);
            if (d.state == MutantState.GRABBING || d.state == MutantState.THROWING) finish(p, d);
            return;
        }
        float s = p.getScale();
        Vec3d c = p.getEyePos().add(p.getRotationVec(1f).multiply(1.6 * s)).subtract(0, 0.5 * s, 0);
        Vec3d feet = new Vec3d(c.x, c.y - t.getHeight() / 2.0, c.z);
        Box b = t.getDimensions(t.getPose()).getBoxAt(feet.x, feet.y, feet.z);
        if (w.isSpaceEmpty(t, b)) {
            if (t instanceof ServerPlayerEntity sp) sp.networkHandler.requestTeleport(feet.x, feet.y, feet.z, sp.getYaw(), sp.getPitch());
            else t.setPosition(feet.x, feet.y, feet.z);
        }
        t.setVelocity(Vec3d.ZERO);
        t.fallDistance = 0;
        if (d.state == MutantState.GRABBING) {
            if (d.animTick % 8 == 0) Fx.burst(w, ParticleTypes.CRIT, pos(t).add(0, t.getHeight() * 0.5, 0), Fx.count(2), 0.3, 0.05);
            if (--d.grabTicks <= 0) startThrow(p, d);
        }
    }

    private static void startThrow(ServerPlayerEntity p, MutantData d) {
        if (d.state != MutantState.GRABBING || !d.holding) return;
        begin(p, d, MutantState.THROWING, MutantAnim.THROW);
    }

    private static void release(ServerPlayerEntity p, MutantData d, ServerWorld w) {
        LivingEntity t = resolve(w, d.grabbed);
        if (t != null) {
            Vec3d v = p.getRotationVec(1f).multiply(cfg().throwStrength).add(0, 0.35, 0);
            t.setVelocity(v);
            t.velocityModified = true;
            t.fallDistance = 0;
            t.damage(w, w.getDamageSources().playerAttack(p), cfg().punchDamage * 0.5f);
            Fx.sound(w, pos(t), ModSounds.THROW, 1.3f, 0.8f);
            Fx.burst(w, ParticleTypes.POOF, pos(t).add(0, t.getHeight() * 0.5, 0), Fx.count(8), 0.4, 0.05);
        }
        releaseGrab(d);
        setCd(p, d, Ability.GRAB_THROW);
    }

    private static void releaseGrab(MutantData d) { d.grabbed = null; d.holding = false; d.grabTicks = 0; }

    // =================================================================== vanilla events

    public static ActionResult onAttack(PlayerEntity player, World world, Hand hand, Entity target, EntityHitResult hit) {
        if (player instanceof ServerPlayerEntity sp && target instanceof LivingEntity) {
            MutantData d = DATA.get(sp.getUuid());
            if (d != null && d.state == MutantState.MUTATED && d.anim == null && d.progress >= 1f) {
                d.leftNext = !d.leftNext;
                cosmetic(sp, d, d.leftNext ? MutantAnim.PUNCH_LEFT : MutantAnim.PUNCH_RIGHT);   // vanilla attack still happens
            }
        }
        return ActionResult.PASS;
    }

    public static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
        if (entity instanceof ServerPlayerEntity sp) {
            MutantData d = DATA.get(sp.getUuid());
            if (d != null && d.state != MutantState.NORMAL) {
                if (source.isIn(DamageTypeTags.IS_FALL)) return false;   // heavy mutants shrug off falls
                if (amount > 0.5f) cosmetic(sp, d, MutantAnim.HURT);
            }
        }
        return true;
    }

    public static void onDeath(LivingEntity entity, DamageSource source) {
        if (entity instanceof ServerPlayerEntity sp) reset(sp, true);
        if (source.getAttacker() instanceof ServerPlayerEntity k && entity != k) {
            MutantData d = DATA.get(k.getUuid());
            if (d != null && d.state == MutantState.MUTATED && d.anim == null && entity.getMaxHealth() >= 18f)
                cosmetic(k, d, MutantAnim.VICTORY);
        }
    }

    public static void onStartTracking(Entity tracked, ServerPlayerEntity viewer) {
        if (tracked instanceof ServerPlayerEntity other) {
            MutantData d = DATA.get(other.getUuid());
            if (d != null && d.state != MutantState.NORMAL)
                ServerPlayNetworking.send(viewer, new Net.SyncS2C(other.getUuid(), d.state.ordinal(), d.anim == null ? 0 : d.anim.ordinal() + 1, d.animTick));
        }
    }

    public static void onEntityLoad(Entity entity, ServerWorld world) {
        // safety net: a pillar that survived a crash is removed when its chunk loads
        if (!Fx.spawningPillar && entity.getCommandTags().contains(Fx.PILLAR_TAG)) world.getServer().execute(entity::discard);
    }

    public static void resync(ServerPlayerEntity p) {
        MutantData d = DATA.get(p.getUuid());
        if (d != null) sync(p, d);
    }

    // =================================================================== reset / shutdown

    /** Safe reset: used on join, respawn, death and disconnect. */
    public static void reset(ServerPlayerEntity p, boolean notify) {
        UUID id = p.getUuid();
        MutantData d = DATA.remove(id);
        if (d != null) releaseGrab(d);
        for (int i = TASKS.size() - 1; i >= 0; i--) {
            Fx.Task t = TASKS.get(i);
            if (id.equals(t.owner())) { t.abort(); TASKS.remove(i); }
        }
        clearAttributes(p);
        if (notify && d != null) {
            Net.SyncS2C pl = new Net.SyncS2C(id, MutantState.NORMAL.ordinal(), 0, 0);
            ServerPlayNetworking.send(p, pl);
            for (ServerPlayerEntity o : PlayerLookup.tracking(p)) ServerPlayNetworking.send(o, pl);
            for (Ability a : Ability.values()) ServerPlayNetworking.send(p, new Net.CooldownS2C(a.ordinal(), 0, 0));
        }
    }

    public static void shutdown() {
        for (Fx.Task t : TASKS) t.abort();
        TASKS.clear();
        DATA.clear();
    }

    private static void ring(Fx.Task t) { TASKS.add(t); }
}
