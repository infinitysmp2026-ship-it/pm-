package com.pixy.mutant;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Server-side visual effects, time-limited tasks and entity selection helpers. Nothing here edits terrain. */
final class Fx {
    static final String PILLAR_TAG = "pixy_mutant_pillar";
    static boolean spawningPillar;
    private static int pillarCounter;
    static final ParticleEffect PURPLE = new DustParticleEffect(0x7A2BD9, 1.6f);

    interface Task {
        /** @return true when finished (and cleaned up) */
        boolean tick();
        void abort();
        UUID owner();
    }

    enum Kind { DUST, ROAR, SHOCK }

    static MutantConfig cfg() { return MutantConfig.get(); }
    static Vec3d pos(Entity e) { return new Vec3d(e.getX(), e.getY(), e.getZ()); }
    static int count(int base) { return Math.max(1, Math.round(base * cfg().particleQuality)); }

    // ------------------------------------------------------------------ basic helpers

    static void sound(ServerWorld w, Vec3d p, SoundEvent e, float vol, float pitch) {
        float v = vol * cfg().soundVolume;
        if (v <= 0.001f) return;
        w.playSound(null, p.x, p.y, p.z, e, SoundCategory.PLAYERS, v, pitch);
    }

    static void burst(ServerWorld w, ParticleEffect e, Vec3d p, int n, double spread, double speed) {
        w.spawnParticles(e, p.x, p.y, p.z, n, spread, spread * 0.5, spread, speed);
    }

    static void debris(ServerWorld w, BlockState s, Vec3d p, int n, double spread) {
        w.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, s), p.x, p.y + 0.2, p.z, n, spread, 0.3, spread, 0.15);
    }

    static void aura(ServerWorld w, Entity e) {
        double wd = e.getWidth() * 0.6, h = e.getHeight();
        w.spawnParticles(PURPLE, e.getX(), e.getY() + h * 0.5, e.getZ(), count(8), wd, h * 0.45, wd, 0.0);
        w.spawnParticles(ParticleTypes.WITCH, e.getX(), e.getY() + h * 0.5, e.getZ(), count(3), wd, h * 0.45, wd, 0.02);
    }

    static BlockState ground(ServerWorld w, BlockPos pos) {
        for (int i = 0; i < 4; i++) {
            BlockPos q = pos.down(i);
            BlockState s = w.getBlockState(q);
            if (!s.isAir() && s.isFullCube(w, q) && !s.hasBlockEntity()) return s;
        }
        return Blocks.STONE.getDefaultState();
    }

    static void shake(ServerWorld w, Vec3d at, float intensity, int ticks) {
        for (ServerPlayerEntity sp : w.getPlayers()) {
            double d2 = sp.squaredDistanceTo(at.x, at.y, at.z);
            if (d2 < 1600) {
                float f = (float) (1.0 - Math.sqrt(d2) / 40.0);
                ServerPlayNetworking.send(sp, new Net.ShakeS2C(intensity * f, ticks));
            }
        }
    }

    // ------------------------------------------------------------------ entity selection / forces

    static boolean eligible(ServerPlayerEntity p, LivingEntity e) {
        if (e == p || !e.isAlive() || e.isSpectator() || e instanceof ArmorStandEntity) return false;
        if (e instanceof PlayerEntity o) {
            if (!cfg().affectPlayers || o.isCreative() || !p.shouldDamagePlayer(o)) return false;
        }
        if (e instanceof TameableEntity t && t.isTamed() && t.isOwner(p)) return false;
        return true;
    }

    static List<LivingEntity> nearby(ServerPlayerEntity p, ServerWorld w, Vec3d c, double r) {
        Box b = new Box(c.x - r, c.y - 1.5, c.z - r, c.x + r, c.y + Math.max(3.0, r * 0.6), c.z + r);
        double r2 = r * r;
        return w.getEntitiesByClass(LivingEntity.class, b, e -> eligible(p, e) && e.squaredDistanceTo(c.x, c.y, c.z) <= r2);
    }

    static void push(LivingEntity e, Vec3d from, double strength, double up) {
        double dx = e.getX() - from.x, dz = e.getZ() - from.z;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1e-3) { dx = 1; dz = 0; len = 1; }
        double res = 1.0 - Math.min(1.0, e.getAttributeValue(EntityAttributes.KNOCKBACK_RESISTANCE));
        Vec3d v = e.getVelocity();
        setVel(e, new Vec3d(v.x + dx / len * strength * res, Math.max(v.y, up * res), v.z + dz / len * strength * res));
    }

    /** Sets velocity and marks it for sync to clients (addVelocity flags the entity as velocity-dirty). */
    static void setVel(Entity e, Vec3d v) {
        e.setVelocity(Vec3d.ZERO);
        e.addVelocity(v.x, v.y, v.z);
    }

    // ------------------------------------------------------------------ tasks

    /** Expanding ring or arc of particles. half = half-angle in radians (PI = full ring). */
    static final class Ring implements Task {
        final ServerWorld w; final Vec3d c; final float maxR; final int life; final UUID owner;
        final BlockState debris; final Kind kind; final double base, half;
        int age;

        Ring(ServerWorld w, Vec3d c, float maxR, int life, UUID owner, BlockState debris, Kind kind, double baseAngle, double half) {
            this.w = w; this.c = c; this.maxR = maxR; this.life = life; this.owner = owner;
            this.debris = debris; this.kind = kind; this.base = baseAngle; this.half = half;
        }

        @Override public boolean tick() {
            age++;
            double r = maxR * age / (double) life;
            int n = Math.max(6, Math.min(72, (int) (r * 5.0 * cfg().particleQuality * (half / Math.PI))));
            for (int i = 0; i <= n; i++) {
                double a = base - half + (2 * half) * i / n;
                double cx = Math.cos(a), sz = Math.sin(a);
                double x = c.x + cx * r, z = c.z + sz * r;
                ParticleEffect pe = kind == Kind.ROAR ? PURPLE : ParticleTypes.CLOUD;
                w.spawnParticles(pe, x, c.y + 0.15, z, 0, cx * 0.15, 0.03, sz * 0.15, 1.0);
                if (kind == Kind.SHOCK && (i & 3) == 0) w.spawnParticles(ParticleTypes.CRIT, x, c.y + 0.3, z, 0, cx * 0.3, 0.1, sz * 0.3, 1.0);
                if (kind == Kind.ROAR && (i & 3) == 0) w.spawnParticles(ParticleTypes.WITCH, x, c.y + 0.5, z, 1, 0.1, 0.2, 0.1, 0.02);
                if (debris != null && (i & 3) == 0) w.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, debris), x, c.y + 0.2, z, 1, 0.1, 0.1, 0.1, 0.05);
            }
            return age >= life;
        }
        @Override public void abort() {}
        @Override public UUID owner() { return owner; }
    }

    /** Ground cracks using the vanilla block-breaking overlay. Purely visual: no block is ever changed. */
    static final class Cracks implements Task {
        final ServerWorld w; final UUID owner; final List<BlockPos> pos = new ArrayList<>();
        final List<Integer> stage = new ArrayList<>(); final int base; final int life; int age;

        Cracks(ServerWorld w, UUID owner, Vec3d c, float r, int life) {
            this.w = w; this.owner = owner; this.life = life;
            this.base = 0x50000000 + (owner.hashCode() & 0x3FFFF) * 64;
            Random rnd = w.random;
            int rays = 7;
            double off = rnd.nextDouble() * Math.PI * 2;
            for (int i = 0; i < rays && pos.size() < 28; i++) {
                double a = off + i * Math.PI * 2 / rays + (rnd.nextDouble() - 0.5) * 0.4;
                for (double d = 1.2; d <= r && pos.size() < 28; d += 1.4) {
                    BlockPos g = findGround(w, c.x + Math.cos(a) * d, c.y, c.z + Math.sin(a) * d);
                    if (g == null) continue;
                    pos.add(g);
                    stage.add(Math.max(1, Math.min(9, (int) (9 - 7 * d / r))));
                }
            }
            for (int i = 0; i < pos.size(); i++) w.setBlockBreakingInfo(base + i, pos.get(i), stage.get(i));
        }

        void clear() { for (int i = 0; i < pos.size(); i++) w.setBlockBreakingInfo(base + i, pos.get(i), -1); }
        @Override public boolean tick() { if (++age >= life) { clear(); return true; } return false; }
        @Override public void abort() { clear(); }
        @Override public UUID owner() { return owner; }
    }

    /** A temporary BlockDisplay "pillar" that rises, stays, sinks and is removed. No real blocks are placed. */
    static final class Pillar implements Task {
        final ServerWorld w; final double x, y, z; final float h; final int delay, life; final String block, tag; final UUID owner;
        final BlockState state;
        Entity e; int age;

        Pillar(ServerWorld w, UUID owner, double x, double y, double z, float h, int delay, int life, BlockState st) {
            this.w = w; this.owner = owner; this.x = x; this.y = y; this.z = z; this.h = h; this.delay = delay; this.life = life;
            this.state = st;
            this.block = Registries.BLOCK.getId(st.getBlock()).toString();
            this.tag = "pixy_p_" + (pillarCounter++);
        }

        private static String tf(float sy) {
            return String.format(Locale.ROOT, "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[0.9f,%.2ff,0.9f]}", sy);
        }

        private void run(String cmd) {
            MinecraftServer s = w.getServer();
            ServerCommandSource src = s.getCommandSource().withWorld(w).withSilent();
            try {
                s.getCommandManager().getDispatcher().execute(cmd, src);
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException ex) {
                PixyMutantPlayer.LOGGER.warn("Pillar command failed: {}", ex.getMessage());
            }
        }

        private void spawn() {
            spawningPillar = true;
            try {
                run(String.format(Locale.ROOT,
                        "summon block_display %.3f %.3f %.3f {block_state:{Name:\"%s\"},Tags:[\"%s\",\"%s\"],interpolation_duration:5,start_interpolation:0,%s}",
                        x - 0.45, y, z - 0.45, block, PILLAR_TAG, tag, tf(0.05f)));
            } finally {
                spawningPillar = false;
            }
            List<Entity> found = w.getEntitiesByClass(Entity.class, new Box(x - 1, y - 1, z - 1, x + 1, y + 2, z + 1), en -> en.getCommandTags().contains(tag));
            if (!found.isEmpty()) e = found.get(0);
            debris(w, state, new Vec3d(x, y, z), count(6), 0.4);
            if (w.random.nextFloat() < 0.3f) w.playSound(null, x, y, z, SoundEvents.BLOCK_STONE_BREAK, SoundCategory.BLOCKS, 0.7f * cfg().soundVolume, 0.6f);
        }

        @Override public boolean tick() {
            age++;
            if (age == delay) { spawn(); return false; }
            if (e == null) return age > delay + life;      // spawn failed: just wait out
            if (e.isRemoved()) return true;
            if (age == delay + 2) run(String.format(Locale.ROOT, "data merge entity %s {start_interpolation:0,interpolation_duration:6,%s}", e.getUuidAsString(), tf(h)));
            if (age == delay + life - 6) run(String.format(Locale.ROOT, "data merge entity %s {start_interpolation:0,interpolation_duration:6,%s}", e.getUuidAsString(), tf(0.05f)));
            if (age >= delay + life) { e.discard(); e = null; return true; }
            return false;
        }
        @Override public void abort() { if (e != null && !e.isRemoved()) e.discard(); e = null; }
        @Override public UUID owner() { return owner; }
    }

    static BlockPos findGround(ServerWorld w, double x, double y, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        for (int by = (int) Math.floor(y) + 2; by > (int) Math.floor(y) - 6; by--) {
            BlockPos q = new BlockPos(bx, by, bz);
            BlockState s = w.getBlockState(q);
            if (!s.isAir() && s.isFullCube(w, q) && w.getBlockState(q.up()).isAir() && w.getWorldBorder().contains(q)) return q;
        }
        return null;
    }

    static void pillars(ServerWorld w, UUID owner, Vec3d c, float r, int life, int max, List<Task> out) {
        Random rnd = w.random;
        int n = Math.min(max, (int) (6 + r * 3));
        for (int i = 0; i < n; i++) {
            double a = rnd.nextDouble() * Math.PI * 2;
            double d = r * (0.3 + 0.7 * rnd.nextDouble());
            double x = c.x + Math.cos(a) * d, z = c.z + Math.sin(a) * d;
            BlockPos g = findGround(w, x, c.y, z);
            if (g == null) continue;
            BlockState st = w.getBlockState(g);
            if (st.hasBlockEntity()) st = Blocks.STONE.getDefaultState();
            float h = 1.2f + rnd.nextFloat() * 2.2f;
            int delay = (int) (d / r * 8) + rnd.nextInt(3) + 1;
            out.add(new Pillar(w, owner, x, g.getY() + 1.0, z, h, delay, life, st));
        }
    }
}
