package de.bausteinchen.ccslopes.convert;

import org.jetbrains.annotations.Nullable;

import com.simibubi.create.content.trains.track.BezierConnection;

/** Implemented by every {@link BezierConnection} through a mixin. */
public interface PartiallyConverted {

    static PartiallyConverted of(BezierConnection curve) {
        return (PartiallyConverted) curve;
    }

    /** The conversion in progress, fitted to the curve's current length, or null if the curve has one material. */
    @Nullable
    PartialConversion ccslopes$getConversion();

    void ccslopes$setConversion(@Nullable PartialConversion conversion);
}
