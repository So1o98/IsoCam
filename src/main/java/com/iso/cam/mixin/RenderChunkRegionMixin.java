package com.iso.cam.mixin;

import com.iso.cam.IsoCutaway;
import net.minecraft.client.renderer.chunk.RenderChunkRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hidden blocks are drawn as air. The real world is not changed. */
@Mixin(RenderChunkRegion.class)
public abstract class RenderChunkRegionMixin {
    @Inject(method = "getBlockState", at = @At("RETURN"), cancellable = true)
    private void isocam$hideBlock(BlockPos pos, CallbackInfoReturnable<BlockState> cir) {
        if (IsoCutaway.isHidden(pos, cir.getReturnValue())) cir.setReturnValue(Blocks.AIR.defaultBlockState());
    }

    @Inject(method = "getFluidState", at = @At("HEAD"), cancellable = true)
    private void isocam$hideFluid(BlockPos pos, CallbackInfoReturnable<FluidState> cir) {
        if (IsoCutaway.isHidden(pos)) cir.setReturnValue(Fluids.EMPTY.defaultFluidState());
    }
}
