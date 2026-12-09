package com.pixy.mutant.mixin.client;

import com.pixy.mutant.client.MutantPose;
import com.pixy.mutant.client.MutantRenderState;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.BipedEntityRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies to the skin model AND armor models, since they share the same render state - so armor follows the mutant. */
@Mixin(BipedEntityModel.class)
public abstract class BipedEntityModelMixin {
    @Shadow @Final public ModelPart head;
    @Shadow @Final public ModelPart body;
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;
    @Shadow @Final public ModelPart rightLeg;
    @Shadow @Final public ModelPart leftLeg;

    @Inject(method = "setAngles(Lnet/minecraft/client/render/entity/state/BipedEntityRenderState;)V", at = @At("TAIL"))
    private void pixy$mutate(BipedEntityRenderState state, CallbackInfo ci) {
        if (state instanceof MutantRenderState r && r.pixy$view().factor > 0.001f) {
            MutantPose.apply(r.pixy$view(), state, head, body, rightArm, leftArm, rightLeg, leftLeg);
        } else {
            MutantPose.reset(head, body, rightArm, leftArm, rightLeg, leftLeg);
        }
    }
}
