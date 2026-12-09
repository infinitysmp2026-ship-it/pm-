package com.pixy.mutant.mixin.client;

import com.pixy.mutant.client.ClientMutantData;
import com.pixy.mutant.client.MutantRenderState;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks the general living-entity renderer (works for players on every 1.21.x layout) and only reacts to players.
 * (File name kept so mixins.json does not need to change.)
 */
@Mixin(LivingEntityRenderer.class)
public abstract class PlayerEntityRendererMixin {
    @Inject(method = "updateRenderState(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/client/render/entity/state/LivingEntityRenderState;F)V",
            at = @At("TAIL"))
    private void pixy$fill(LivingEntity entity, LivingEntityRenderState state, float tickDelta, CallbackInfo ci) {
        if (entity instanceof AbstractClientPlayerEntity player && state instanceof MutantRenderState r) {
            ClientMutantData.fill(player, tickDelta, r.pixy$view());
        }
    }
}
