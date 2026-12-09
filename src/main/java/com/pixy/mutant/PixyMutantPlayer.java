package com.pixy.mutant;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class PixyMutantPlayer implements ModInitializer {
    public static final String MOD_ID = "pixy_mutant_player";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static Identifier id(String path) { return Identifier.of(MOD_ID, path); }

    @Override
    public void onInitialize() {
        MutantConfig.load();
        ModSounds.register();
        Net.registerPayloads();

        ServerPlayNetworking.registerGlobalReceiver(Net.AbilityC2S.ID, (payload, ctx) -> {
            var player = ctx.player();
            ctx.server().execute(() -> MutantManager.request(player, payload.ability()));
        });

        ServerTickEvents.END_SERVER_TICK.register(MutantManager::tick);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> MutantManager.reset(handler.getPlayer(), false));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> MutantManager.reset(handler.getPlayer(), false));
        ServerPlayerEvents.AFTER_RESPAWN.register((oldP, newP, alive) -> MutantManager.reset(newP, true));
        ServerLivingEntityEvents.AFTER_DEATH.register(MutantManager::onDeath);
        ServerLivingEntityEvents.ALLOW_DAMAGE.register(MutantManager::allowDamage);
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((p, from, to) -> MutantManager.resync(p));
        EntityTrackingEvents.START_TRACKING.register(MutantManager::onStartTracking);
        AttackEntityCallback.EVENT.register(MutantManager::onAttack);
        ServerEntityEvents.ENTITY_LOAD.register(MutantManager::onEntityLoad);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> MutantManager.shutdown());

        LOGGER.info("Pixy Mutant Player loaded");
    }
}
