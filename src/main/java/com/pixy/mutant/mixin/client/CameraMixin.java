package com.pixy.mutant.mixin.client;

import com.pixy.mutant.client.Shake;
import net.minecraft.client.render.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow public abstract float getYaw();
    @Shadow public abstract float getPitch();

    @Inject(method = "update", at = @At("TAIL"))
    private void pixy$shake(CallbackInfo ci) {
        if (Shake.current() <= 0.001f) return;
        setRotation(getYaw() + Shake.yaw(), getPitch() + Shake.pitch());
    }
}
