package com.iso.cam.mixin;

import com.iso.cam.IsoCamera;
import net.minecraft.client.renderer.culling.Frustum;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Frustum.class)
public abstract class FrustumMixin {
    /** With a flat projection this vanilla loop can run forever and freeze the game, so skip it. */
    @Inject(method = "offsetToFullyIncludeCameraCube", at = @At("HEAD"), cancellable = true)
    private void isocam$skipOffset(int size, CallbackInfoReturnable<Frustum> cir) {
        if (IsoCamera.isActive()) cir.setReturnValue((Frustum) (Object) this);
    }
}
