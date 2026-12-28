package de.bausteinchen.ccslopes.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import de.bausteinchen.ccslopes.convert.TrackSwap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Keeps the curves of a track on the client when only its material changes, otherwise they flicker and players can fall
 * through them for some seconds. The first removal in this method is the one for clients. Not vital, so it may fail.
 */
@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin {

    @WrapOperation(method = "setBlockState", require = 0, at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/level/chunk/LevelChunk;removeBlockEntity(Lnet/minecraft/core/BlockPos;)V"))
    private void ccslopes$keepCurves(LevelChunk chunk, BlockPos pos, Operation<Void> original,
            @Local(argsOnly = true) BlockState newState, @Local(ordinal = 1) BlockState oldState) {
        if (!TrackSwap.keepsBlockEntity(oldState, newState, chunk.getBlockEntities().get(pos)))
            original.call(chunk, pos);
    }
}
