package de.bausteinchen.ccslopes.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.simibubi.create.content.contraptions.actors.roller.RollerMovementBehaviour;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.kinetics.base.BlockBreakingMovementBehaviour;

import de.bausteinchen.ccslopes.roller.RollerProtection;

/** Roller guard: a roller that reaches sloped track drops the block it was still breaking. */
@Mixin(value = BlockBreakingMovementBehaviour.class, remap = false)
public abstract class BlockBreakingMovementBehaviourMixin {

    @Inject(method = "tickBreaker", at = @At("HEAD"), cancellable = true)
    private void ccslopes$stopBreakingOnSlope(MovementContext context, CallbackInfo ci) {
        if (!((Object) this instanceof RollerMovementBehaviour) || context.world.isClientSide
                || !context.data.contains("BreakingPos"))
            return;
        if (!RollerProtection.pausedOnSlope(context))
            return;
        ((BlockBreakingMovementBehaviour) (Object) this).cancelStall(context);
        ci.cancel();
    }
}
