package de.bausteinchen.ccslopes.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackMaterial;
import com.simibubi.create.content.trains.track.TrackRenderer;

import de.bausteinchen.ccslopes.convert.PartialConversion;
import de.bausteinchen.ccslopes.convert.PartiallyConverted;
import de.bausteinchen.ccslopes.convert.TrackConversion;

/** Without Flywheel: draws converted segments with the model of their new material. */
@Mixin(value = TrackRenderer.class, remap = false)
public abstract class TrackRendererMixin {

    /** Create asks for the material once per segment. The loop starts at 1 and only draws from the primary end. */
    @WrapOperation(method = "renderBezierTurn", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/trains/track/BezierConnection;getMaterial()Lcom/simibubi/create/content/trains/track/TrackMaterial;"))
    private static TrackMaterial ccslopes$segmentMaterial(BezierConnection curve, Operation<TrackMaterial> original,
            @Local(ordinal = 0) int i) {
        PartialConversion conversion = PartiallyConverted.of(curve).ccslopes$getConversion();
        TrackMaterial target = TrackConversion.targetOf(conversion);
        return target != null && conversion.isConverted((i - 1) / 2) ? target : original.call(curve);
    }
}
