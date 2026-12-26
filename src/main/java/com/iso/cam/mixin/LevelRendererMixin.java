package com.iso.cam.mixin;

import com.iso.cam.IsoCamera;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    /** Clouds would sit between the camera and the ground. */
    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
    private void isocam$noClouds(CallbackInfo ci) {
        if (IsoCamera.isActive()) ci.cancel();
    }
}
