package de.bausteinchen.ccslopes.track;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.FakeTrackBlock;
import com.simibubi.create.content.trains.track.ITrackBlock;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import com.simibubi.create.content.trains.track.TrackShape;

import de.bausteinchen.ccslopes.geometry.LinePath;
import de.bausteinchen.ccslopes.geometry.TrackPath;
import de.bausteinchen.ccslopes.geometry.Vec3d;
import de.bausteinchen.ccslopes.geometry.WorldProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Bridges Create's track data to the Minecraft-free {@link TrackPath}. */
public final class TrackPaths {
    private TrackPaths() {}

    /** Wraps a Create bezier connection, always read from its primary side so the result is direction independent. */
    public static final class BezierPath implements TrackPath {
        private final BezierConnection bc;

        public BezierPath(BezierConnection bc) {
            this.bc = bc.isPrimary() ? bc : bc.secondary();
        }

        @Override public Vec3d position(double t) { return of(bc.getPosition(t)); }
        @Override public Vec3d normal(double t) { return of(bc.getNormal(t)); }
        @Override public double length() { return bc.getLength(); }
    }

    public static Vec3d of(Vec3 v) {
        return new Vec3d(v.x, v.y, v.z);
    }

    public static Optional<TrackPath> resolve(BlockGetter level, TrackTarget target) {
        return switch (target.kind()) {
            case BEZIER -> bezier(level, target.pos(), target.other()).map(BezierPath::new);
            case RAMP -> ramp(level, target.pos());
        };
    }

    public static Optional<BezierConnection> bezier(BlockGetter level, BlockPos pos, BlockPos other) {
        if (!(level.getBlockEntity(pos) instanceof TrackBlockEntity tbe))
            return Optional.empty();
        return Optional.ofNullable(tbe.getConnections().get(other));
    }

    /** Sorted list of the curve connections of a track block, for cycling with sneak-click. */
    public static List<BlockPos> connections(BlockGetter level, BlockPos pos) {
        List<BlockPos> out = new ArrayList<>();
        if (level.getBlockEntity(pos) instanceof TrackBlockEntity tbe)
            out.addAll(tbe.getConnections().keySet());
        out.sort(BlockPos::compareTo);
        return out;
    }

    public static boolean isRamp(BlockState state) {
        return state.getBlock() instanceof TrackBlock && state.hasProperty(TrackBlock.SHAPE)
                && state.getValue(TrackBlock.SHAPE).getAxes().size() == 1
                && state.getValue(TrackBlock.SHAPE).getAxes().get(0).y > 0;
    }

    /** Follows a chain of equally oriented 45 degree ramp blocks and returns its centre line. */
    public static Optional<TrackPath> ramp(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!isRamp(state))
            return Optional.empty();
        TrackShape shape = state.getValue(TrackBlock.SHAPE);
        Vec3 axis = shape.getAxes().get(0); // y == 1, horizontal part points uphill
        BlockPos step = BlockPos.containing(axis.x, 1, axis.z);

        BlockPos low = pos, high = pos;
        for (int i = 0; i < 256; i++) {
            BlockPos next = low.subtract(step);
            BlockState s = level.getBlockState(next);
            if (!isRamp(s) || s.getValue(TrackBlock.SHAPE) != shape) break;
            low = next;
        }
        for (int i = 0; i < 256; i++) {
            BlockPos next = high.offset(step);
            BlockState s = level.getBlockState(next);
            if (!isRamp(s) || s.getValue(TrackBlock.SHAPE) != shape) break;
            high = next;
        }
        Vec3 half = axis.scale(0.5);
        Vec3 from = Vec3.atCenterOf(low).subtract(half);
        Vec3 to = Vec3.atCenterOf(high).add(half);
        return Optional.of(new LinePath(of(from), of(to)));
    }

    /** World probe reading real blocks: tracks are left out, replaceable blocks may be filled. */
    public static WorldProbe probe(BlockGetter level) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        return (x, y, z) -> {
            BlockState s = level.getBlockState(m.set(x, y, z));
            if (s.getBlock() instanceof ITrackBlock || s.getBlock() instanceof FakeTrackBlock)
                return WorldProbe.Kind.TRACK;
            if (s.isAir() || s.canBeReplaced())
                return WorldProbe.Kind.REPLACEABLE;
            return WorldProbe.Kind.SOLID;
        };
    }
}
