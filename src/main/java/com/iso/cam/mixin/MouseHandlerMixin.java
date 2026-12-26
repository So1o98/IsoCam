package com.iso.cam.mixin;

import com.iso.cam.IsoCamera;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;

    /** The mouse moves our cursor instead of turning the player's head. */
    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void isocam$moveCursor(double time, CallbackInfo ci) {
        if (IsoCamera.isActive()) {
            IsoCamera.moveCursor(this.accumulatedDX, this.accumulatedDY);
            ci.cancel();
        }
    }
}
