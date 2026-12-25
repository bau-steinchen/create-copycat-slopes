package de.bausteinchen.ccslopes.compat.railways.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.simibubi.create.content.contraptions.actors.roller.PaveTask;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackMaterial;

import de.bausteinchen.ccslopes.compat.railways.TrackReplaceHook;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** "Replace Tracks" of Steam 'n' Rails, see {@link TrackReplaceHook}. Both injections only work together. */
@Pseudo
@Mixin(targets = "com.railwayteam.railways.content.roller_extensions.TrackReplacePaver", remap = false)
public abstract class TrackReplacePaverMixin {

    @Redirect(method = "pave", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/trains/track/BezierConnection;getMaterial()Lcom/simibubi/create/content/trains/track/TrackMaterial;"))
    private static TrackMaterial ccslopes$materialToCompare(BezierConnection curve, MovementContext context, BlockPos pos,
            BlockState stateToPaveWith, PaveTask trackProfile) {
        return TrackReplaceHook.materialToCompare(curve, context, stateToPaveWith);
    }

    @Inject(method = "pave", at = @At("HEAD"))
    private static void ccslopes$beforePave(MovementContext context, BlockPos pos, BlockState stateToPaveWith,
            PaveTask trackProfile, CallbackInfo ci) {
        TrackReplaceHook.beforePave(context, stateToPaveWith);
    }
}
