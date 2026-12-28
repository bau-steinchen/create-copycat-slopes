package de.bausteinchen.ccslopes.gametest.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.simibubi.create.content.trains.track.BezierConnection;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/**
 * Behaves like the mixin of Steam 'n' Rails to the same method: sets the return value at the end, which skips every
 * injection that comes later at the same place. Applied before ours, which is up to the order of the mods otherwise.
 */
@Mixin(value = BezierConnection.class, priority = 500, remap = false)
public abstract class CancellingWriteMixin {
    @Inject(method = "write(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/nbt/CompoundTag;", at = @At("RETURN"),
            cancellable = true)
    private void ccslopes$cancel(BlockPos localTo, CallbackInfoReturnable<CompoundTag> cir) {
        cir.setReturnValue(cir.getReturnValue());
    }
}
