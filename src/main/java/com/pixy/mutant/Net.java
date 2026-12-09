package com.pixy.mutant;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.Uuids;

import java.util.UUID;

public final class Net {
    private static Identifier id(String s) { return PixyMutantPlayer.id(s); }

    /** Client -> server: "I pressed ability key #n". The server validates everything. */
    public record AbilityC2S(int ability) implements CustomPayload {
        public static final Id<AbilityC2S> ID = new Id<>(id("ability"));
        public static final PacketCodec<RegistryByteBuf, AbilityC2S> CODEC =
                PacketCodec.tuple(PacketCodecs.VAR_INT, AbilityC2S::ability, AbilityC2S::new);
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }

    /** Server -> clients: state + current animation of one mutant. anim is ordinal+1, 0 = none. */
    public record SyncS2C(UUID player, int state, int anim, int tick) implements CustomPayload {
        public static final Id<SyncS2C> ID = new Id<>(id("sync"));
        public static final PacketCodec<RegistryByteBuf, SyncS2C> CODEC = PacketCodec.tuple(
                Uuids.PACKET_CODEC, SyncS2C::player,
                PacketCodecs.VAR_INT, SyncS2C::state,
                PacketCodecs.VAR_INT, SyncS2C::anim,
                PacketCodecs.VAR_INT, SyncS2C::tick,
                SyncS2C::new);
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }

    public record ShakeS2C(float intensity, int ticks) implements CustomPayload {
        public static final Id<ShakeS2C> ID = new Id<>(id("shake"));
        public static final PacketCodec<RegistryByteBuf, ShakeS2C> CODEC = PacketCodec.tuple(
                PacketCodecs.FLOAT, ShakeS2C::intensity,
                PacketCodecs.VAR_INT, ShakeS2C::ticks,
                ShakeS2C::new);
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }

    public record CooldownS2C(int ability, int remaining, int max) implements CustomPayload {
        public static final Id<CooldownS2C> ID = new Id<>(id("cooldown"));
        public static final PacketCodec<RegistryByteBuf, CooldownS2C> CODEC = PacketCodec.tuple(
                PacketCodecs.VAR_INT, CooldownS2C::ability,
                PacketCodecs.VAR_INT, CooldownS2C::remaining,
                PacketCodecs.VAR_INT, CooldownS2C::max,
                CooldownS2C::new);
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }

    public static void registerPayloads() {
        PayloadTypeRegistry.playC2S().register(AbilityC2S.ID, AbilityC2S.CODEC);
        PayloadTypeRegistry.playS2C().register(SyncS2C.ID, SyncS2C.CODEC);
        PayloadTypeRegistry.playS2C().register(ShakeS2C.ID, ShakeS2C.CODEC);
        PayloadTypeRegistry.playS2C().register(CooldownS2C.ID, CooldownS2C.CODEC);
    }
}
