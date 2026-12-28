package de.bausteinchen.ccslopes.compat.railways.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.simibubi.create.content.contraptions.actors.roller.PaveTask;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackMaterial;

import de.bausteinchen.ccslopes.compat.railways.TrackReplaceHook;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Gives back what "Replace Tracks" of Steam 'n' Rails replaces, see {@link TrackReplaceHook}. Each part works alone. */
@Pseudo
@Mixin(targets = "com.railwayteam.railways.content.roller_extensions.TrackReplacePaver", remap = false)
public abstract class TrackReturnMixin {

    @Redirect(method = "pave", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private static boolean ccslopes$returnBlock(Level level, BlockPos trackPos, BlockState newTrack, int flags,
            MovementContext context, BlockPos pos, BlockState stateToPaveWith, PaveTask trackProfile) {
        return TrackReplaceHook.replaceBlock(level, trackPos, newTrack, flags, context);
    }

    /** The first call sets the end below the roller; the second one only copies it to the other end. */
    @Redirect(method = "pave", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lcom/simibubi/create/content/trains/track/BezierConnection;setMaterial(Lcom/simibubi/create/content/trains/track/TrackMaterial;)V"))
    private static void ccslopes$returnCurve(BezierConnection curve, TrackMaterial newMaterial,
            MovementContext context, BlockPos pos, BlockState stateToPaveWith, PaveTask trackProfile) {
        TrackReplaceHook.replaceCurve(curve, newMaterial, context);
    }
}
