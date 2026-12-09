package com.pixy.mutant.mixin.client;

import com.pixy.mutant.client.MutantRenderState;
import com.pixy.mutant.client.MutantView;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(PlayerEntityRenderState.class)
public class PlayerEntityRenderStateMixin implements MutantRenderState {
    @Unique private final MutantView pixy$view = new MutantView();

    @Override public MutantView pixy$view() { return pixy$view; }
}
