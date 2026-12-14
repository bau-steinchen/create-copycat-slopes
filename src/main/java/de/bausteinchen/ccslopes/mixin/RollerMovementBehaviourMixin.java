package de.bausteinchen.ccslopes.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.simibubi.create.content.contraptions.actors.roller.RollerMovementBehaviour;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;

import de.bausteinchen.ccslopes.roller.RollerProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Roller guard: no breaking and no paving on sloped track, and never breaking copycats. */
@Mixin(value = RollerMovementBehaviour.class, remap = false)
public abstract class RollerMovementBehaviourMixin {

    @Inject(method = "visitNewPosition", at = @At("HEAD"), cancellable = true)
    private void ccslopes$skipOnSlope(MovementContext context, BlockPos pos, CallbackInfo ci) {
        if (RollerProtection.pausedOnSlope(context))
            ci.cancel();
    }

    @Inject(method = "triggerPaver", at = @At("HEAD"), cancellable = true)
    private void ccslopes$noPavingOnSlope(MovementContext context, BlockPos pos, CallbackInfo ci) {
        if (RollerProtection.pausedOnSlope(context))
            ci.cancel();
    }

    @Inject(method = "canBreak", at = @At("HEAD"), cancellable = true)
    private void ccslopes$spareCopycats(Level world, BlockPos breakingPos, BlockState state,
            CallbackInfoReturnable<Boolean> cir) {
        if (RollerProtection.protectedBlock(state))
            cir.setReturnValue(false);
    }
}
