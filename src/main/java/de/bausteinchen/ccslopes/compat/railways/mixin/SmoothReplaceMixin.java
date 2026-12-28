package de.bausteinchen.ccslopes.compat.railways.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.simibubi.create.content.contraptions.actors.roller.PaveTask;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;

import de.bausteinchen.ccslopes.compat.railways.TrackReplaceHook;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Takes over ordinary track blocks from "Replace Tracks" of Steam 'n' Rails, see {@link TrackReplaceHook}. */
@Pseudo
@Mixin(targets = "com.railwayteam.railways.content.roller_extensions.TrackReplacePaver", remap = false)
public abstract class SmoothReplaceMixin {

    @Redirect(method = "pave", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private static BlockState ccslopes$stateToReplace(Level level, BlockPos trackPos, MovementContext context, BlockPos pos,
            BlockState stateToPaveWith, PaveTask trackProfile) {
        return TrackReplaceHook.stateToReplace(level, trackPos, context, stateToPaveWith);
    }
}
