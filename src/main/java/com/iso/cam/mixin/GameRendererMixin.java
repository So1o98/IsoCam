package com.iso.cam.mixin;

import com.iso.cam.IsoCamera;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "getProjectionMatrix", at = @At("HEAD"), cancellable = true)
    private void isocam$projection(double fov, CallbackInfoReturnable<Matrix4f> cir) {
        if (IsoCamera.isActive()) cir.setReturnValue(IsoCamera.projection());
    }

    @Inject(method = "pick(F)V", at = @At("HEAD"), cancellable = true)
    private void isocam$pick(float partialTick, CallbackInfo ci) {
        if (IsoCamera.isActive()) {
            IsoCamera.pick();
            ci.cancel();
        }
    }

    @Inject(method = "bobView", at = @At("HEAD"), cancellable = true)
    private void isocam$noBobbing(PoseStack poseStack, float partialTick, CallbackInfo ci) {
        if (IsoCamera.isActive()) ci.cancel();
    }
}
