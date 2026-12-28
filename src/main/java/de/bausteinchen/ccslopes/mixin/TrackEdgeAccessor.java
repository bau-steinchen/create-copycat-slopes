package de.bausteinchen.ccslopes.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.track.TrackMaterial;

@Mixin(value = TrackEdge.class, remap = false)
public interface TrackEdgeAccessor {
    @Accessor("trackMaterial")
    void ccslopes$setTrackMaterial(TrackMaterial material);
}
