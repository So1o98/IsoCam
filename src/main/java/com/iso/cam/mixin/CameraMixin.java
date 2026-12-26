package com.iso.cam.mixin;

import com.iso.cam.IsoCamera;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow protected abstract void setRotation(float yRot, float xRot);
    @Shadow protected abstract void setPosition(double x, double y, double z);

    @Inject(method = "setup", at = @At("TAIL"))
    private void isocam$setup(BlockGetter level, Entity entity, boolean detached, boolean mirrored,
                              float partialTick, CallbackInfo ci) {
        if (!IsoCamera.isActive()) return;
        IsoCamera.updateFrame(entity);
        this.setRotation(IsoCamera.yaw(), IsoCamera.pitch());
        this.setPosition(
                Mth.lerp(partialTick, entity.xo, entity.getX()),
                Mth.lerp(partialTick, entity.yo, entity.getY()) + IsoCamera.eyeHeight(),
                Mth.lerp(partialTick, entity.zo, entity.getZ()));
    }
}
