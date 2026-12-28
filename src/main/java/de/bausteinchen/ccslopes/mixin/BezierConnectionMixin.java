package de.bausteinchen.ccslopes.mixin;

import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackMaterial;

import de.bausteinchen.ccslopes.convert.PartialConversion;
import de.bausteinchen.ccslopes.convert.PartiallyConverted;
import de.bausteinchen.ccslopes.convert.TrackConversion;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;

/** Lets a curve remember which of its segments already have another track material, and gives back both kinds. */
@Mixin(value = BezierConnection.class, remap = false)
public abstract class BezierConnectionMixin implements PartiallyConverted {
    @Shadow
    protected TrackMaterial trackMaterial;

    @Unique
    @Nullable
    private PartialConversion ccslopes$conversion;

    @Shadow
    public abstract int getTrackItemCost();

    @Shadow
    public abstract boolean isPrimary();

    @Override
    @Nullable
    public PartialConversion ccslopes$getConversion() {
        // Fitted here and not while loading: measuring the curve makes Create cache its length, too early for slopes
        // whose ends still get moved.
        return ccslopes$conversion == null ? null : ccslopes$conversion.fitTo(getTrackItemCost()).orElse(null);
    }

    @Override
    public void ccslopes$setConversion(@Nullable PartialConversion conversion) {
        ccslopes$conversion = conversion;
    }

    @Inject(method = "<init>(Lnet/minecraft/nbt/CompoundTag;Lnet/minecraft/core/BlockPos;)V", at = @At("RETURN"))
    private void ccslopes$load(CompoundTag compound, BlockPos localTo, CallbackInfo ci) {
        ccslopes$conversion = TrackConversion.load(compound, trackMaterial);
    }

    /**
     * Wraps the method because an injection at its end can be skipped: Steam 'n' Rails sets the return value there, and
     * depending on the order of the mods it comes first. Then neither players nor the world save get the state.
     */
    @WrapMethod(method = "write(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/nbt/CompoundTag;")
    private CompoundTag ccslopes$save(BlockPos localTo, Operation<CompoundTag> original) {
        CompoundTag compound = original.call(localTo);
        if (ccslopes$conversion != null)
            compound.put(TrackConversion.NBT_KEY, TrackConversion.save(ccslopes$conversion));
        return compound;
    }

    /** The state is counted from the primary end, so the other end gets it unchanged. */
    @Inject(method = { "clone()Lcom/simibubi/create/content/trains/track/BezierConnection;", "secondary" }, at = @At("RETURN"))
    private void ccslopes$copy(CallbackInfoReturnable<BezierConnection> cir) {
        PartiallyConverted.of(cir.getReturnValue()).ccslopes$setConversion(ccslopes$conversion);
    }

    /** Setting a material always means the whole curve, whoever does it. */
    @Inject(method = "setMaterial", at = @At("HEAD"))
    private void ccslopes$wholeCurveReplaced(TrackMaterial material, CallbackInfo ci) {
        ccslopes$conversion = null;
    }

    /** Create drops one track at every second segment; each group drops what it is made of. */
    @WrapOperation(method = "spawnItems", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/trains/track/BezierConnection;getMaterial()Lcom/simibubi/create/content/trains/track/TrackMaterial;"))
    private TrackMaterial ccslopes$dropMaterial(BezierConnection self, Operation<TrackMaterial> original,
            @Local BezierConnection.Segment segment) {
        PartialConversion conversion = ccslopes$getConversion();
        TrackMaterial target = TrackConversion.targetOf(conversion);
        if (target == null)
            return original.call(self);
        int drop = segment.index / 2;
        int group = isPrimary() ? drop : conversion.groups() - 1 - drop;
        return conversion.isConverted(group) ? target : original.call(self);
    }

    @WrapOperation(method = "addItemsToPlayer", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/trains/track/BezierConnection;getTrackItemCost()I"))
    private int ccslopes$giveRemaining(BezierConnection self, Operation<Integer> original) {
        PartialConversion conversion = ccslopes$getConversion();
        return conversion == null ? original.call(self) : conversion.remainingCount();
    }

    @Inject(method = "addItemsToPlayer", at = @At("TAIL"))
    private void ccslopes$giveConverted(Player player, CallbackInfo ci) {
        PartialConversion conversion = ccslopes$getConversion();
        TrackMaterial target = TrackConversion.targetOf(conversion);
        if (target == null)
            return;
        for (int tracks = conversion.convertedCount(); tracks > 0; tracks -= 64)
            player.getInventory().placeItemBackInInventory(target.asStack(Math.min(64, tracks)));
    }
}
