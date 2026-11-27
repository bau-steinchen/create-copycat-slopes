package de.bausteinchen.ccslopes.track;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Identifies the track the bed is planned for.
 *
 * @param kind  bezier connection or a chain of block based 45 degree ramps
 * @param pos   bezier: position of one track block entity of the connection; ramp: any ramp block of the chain
 * @param other bezier: the other end of the connection (key in {@code TrackBlockEntity#getConnections()});
 *              ramp: same as pos
 */
public record TrackTarget(Kind kind, BlockPos pos, BlockPos other) {
    public enum Kind { BEZIER, RAMP }

    public static final StreamCodec<ByteBuf, TrackTarget> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT.map(i -> Kind.values()[Math.floorMod(i, Kind.values().length)], Kind::ordinal),
            TrackTarget::kind,
            BlockPos.STREAM_CODEC, TrackTarget::pos,
            BlockPos.STREAM_CODEC, TrackTarget::other,
            TrackTarget::new);

    public static TrackTarget bezier(BlockPos be, BlockPos other) {
        return new TrackTarget(Kind.BEZIER, be.immutable(), other.immutable());
    }

    public static TrackTarget ramp(BlockPos pos) {
        return new TrackTarget(Kind.RAMP, pos.immutable(), pos.immutable());
    }

    /** Default file name, based on the lower corner of the track. */
    public String defaultName() {
        BlockPos p = kind == Kind.BEZIER && other.compareTo(pos) < 0 ? other : pos;
        return "slope_" + p.getX() + "_" + p.getZ();
    }
}
