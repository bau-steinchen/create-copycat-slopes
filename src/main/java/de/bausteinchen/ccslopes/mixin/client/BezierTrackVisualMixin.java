package de.bausteinchen.ccslopes.mixin.client;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackMaterial;
import com.simibubi.create.foundation.render.SpecialModels;

import de.bausteinchen.ccslopes.convert.PartialConversion;
import de.bausteinchen.ccslopes.convert.PartiallyConverted;
import de.bausteinchen.ccslopes.convert.TrackConversion;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.instance.InstanceType;
import dev.engine_room.flywheel.api.instance.Instancer;
import dev.engine_room.flywheel.api.instance.InstancerProvider;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.lib.instance.InstanceTypes;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;

/**
 * With Flywheel: creates the instances of converted segments from the model of their new material. Create then places
 * and deletes them like all others, and addons that swap the arrays later (Steam 'n' Rails monorails) keep working.
 */
@Mixin(targets = "com.simibubi.create.content.trains.track.TrackVisual$BezierTrackVisual", remap = false)
public abstract class BezierTrackVisualMixin {
    @Shadow
    @Final
    private TransformedInstance[] ties;
    @Shadow
    @Final
    private TransformedInstance[] left;

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE",
            target = "Ldev/engine_room/flywheel/api/instance/InstancerProvider;instancer(Ldev/engine_room/flywheel/api/instance/InstanceType;Ldev/engine_room/flywheel/api/model/Model;)Ldev/engine_room/flywheel/api/instance/Instancer;"))
    private Instancer<?> ccslopes$rememberProvider(InstancerProvider provider, InstanceType<?> type, Model model,
            Operation<Instancer<?>> original, @Share("provider") LocalRef<InstancerProvider> shared) {
        shared.set(provider);
        return original.call(provider, type, model);
    }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE",
            target = "Ldev/engine_room/flywheel/api/instance/Instancer;createInstances([Ldev/engine_room/flywheel/api/instance/Instance;)V"))
    private void ccslopes$createPerSegment(Instancer<?> instancer, Instance[] instances, Operation<Void> original,
            @Local(argsOnly = true) BezierConnection curve, @Share("provider") LocalRef<InstancerProvider> shared) {
        PartialConversion conversion = PartiallyConverted.of(curve).ccslopes$getConversion();
        TrackMaterial target = TrackConversion.targetOf(conversion);
        if (target == null) {
            original.call(instancer, instances);
            return;
        }
        TrackMaterial.TrackModelHolder models = target.getModelHolder();
        PartialModel model = instances == ties ? models.tie() : instances == left ? models.leftSegment() : models.rightSegment();
        Instancer<TransformedInstance> converted = shared.get().instancer(InstanceTypes.TRANSFORMED, SpecialModels.flatChunk(model));
        for (int segment = 0; segment < instances.length; segment++)
            instances[segment] = conversion.isConverted(segment / 2) ? converted.createInstance() : instancer.createInstance();
    }
}
