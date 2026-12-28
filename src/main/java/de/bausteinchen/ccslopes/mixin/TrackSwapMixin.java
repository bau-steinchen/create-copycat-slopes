package de.bausteinchen.ccslopes.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.simibubi.create.content.trains.track.TrackBlock;

import de.bausteinchen.ccslopes.convert.TrackSwap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Keeps Create from taking a track out of its graph and adding it again while {@link TrackSwap} only changes the
 * material. Runs before the mixins of other mods, so that they do not react either.
 */
@Mixin(value = TrackBlock.class, priority = 500)
public abstract class TrackSwapMixin {

    @Inject(method = "onRemove", at = @At("HEAD"), cancellable = true)
    private void ccslopes$keepInGraph(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving,
            CallbackInfo ci) {
        if (TrackSwap.isActive(level, pos))
            ci.cancel();
    }

    @Inject(method = "onPlace", at = @At("HEAD"), cancellable = true)
    private void ccslopes$alreadyInGraph(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moving,
            CallbackInfo ci) {
        if (TrackSwap.isActive(level, pos))
            ci.cancel();
    }
}
