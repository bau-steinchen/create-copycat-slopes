package de.bausteinchen.ccslopes.mixin;

import java.util.ArrayList;
import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import com.simibubi.create.content.schematics.requirement.ItemRequirement.ItemUseType;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import com.simibubi.create.content.trains.track.TrackMaterial;

import de.bausteinchen.ccslopes.convert.PartialConversion;
import de.bausteinchen.ccslopes.convert.PartiallyConverted;
import de.bausteinchen.ccslopes.convert.TrackConversion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Schematic cost of partially converted curves: both materials, as many of each as the curve contains. */
@Mixin(value = TrackBlock.class, remap = false)
public abstract class TrackBlockMixin {

    @Shadow
    public abstract TrackMaterial getMaterial();

    @WrapOperation(method = "getRequiredItems", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/trains/track/BezierConnection;getTrackItemCost()I"))
    private int ccslopes$remainingCost(BezierConnection curve, Operation<Integer> original) {
        PartialConversion conversion = PartiallyConverted.of(curve).ccslopes$getConversion();
        return conversion == null ? original.call(curve) : conversion.remainingCount();
    }

    @ModifyReturnValue(method = "getRequiredItems", at = @At("RETURN"))
    private ItemRequirement ccslopes$addConverted(ItemRequirement original, BlockState state, BlockEntity be) {
        if (!(be instanceof TrackBlockEntity track))
            return original;
        List<ItemStack> extra = new ArrayList<>();
        for (BezierConnection curve : track.getConnections().values()) {
            PartialConversion conversion = PartiallyConverted.of(curve).ccslopes$getConversion();
            TrackMaterial target = TrackConversion.targetOf(conversion);
            if (target == null || !curve.isPrimary())
                continue;
            ccslopes$addStacks(extra, target, conversion.convertedCount());
            // Create charges a single track for a curve that is not made of this block's material
            if (curve.getMaterial() != getMaterial())
                ccslopes$addStacks(extra, curve.getMaterial(), conversion.remainingCount() - 1);
        }
        return extra.isEmpty() ? original : original.union(new ItemRequirement(ItemUseType.CONSUME, extra));
    }

    @Unique
    private static void ccslopes$addStacks(List<ItemStack> stacks, TrackMaterial material, int count) {
        for (int left = count; left > 0; left -= 64)
            stacks.add(material.asStack(Math.min(64, left)));
    }
}
