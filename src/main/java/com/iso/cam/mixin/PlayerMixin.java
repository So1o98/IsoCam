package com.iso.cam.mixin;

import com.iso.cam.EdgeGuard;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public abstract class PlayerMixin {
    /** The same place Minecraft stops you falling off ledges while sneaking. */
    @Inject(method = "maybeBackOffFromEdge", at = @At("RETURN"), cancellable = true)
    private void isocam$edgeGuard(Vec3 movement, MoverType type, CallbackInfoReturnable<Vec3> cir) {
        if (type == MoverType.SELF && (Object) this instanceof LocalPlayer player) {
            cir.setReturnValue(EdgeGuard.limit(player, cir.getReturnValue()));
        }
    }
}
