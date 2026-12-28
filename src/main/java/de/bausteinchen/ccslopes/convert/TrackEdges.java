package de.bausteinchen.ccslopes.convert;

import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackGraphHelper;
import com.simibubi.create.content.trains.graph.TrackGraphLocation;
import com.simibubi.create.content.trains.graph.TrackNode;
import com.simibubi.create.content.trains.graph.TrackNodeLocation;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.ITrackBlock;
import com.simibubi.create.content.trains.track.TrackMaterial;

import de.bausteinchen.ccslopes.mixin.TrackEdgeAccessor;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Keeps the track material in Create's track graph up to date when tracks change without the graph noticing. Create
 * uses it on the server only, to check whether a bogey fits on the track, and saves it; clients need no update.
 */
public final class TrackEdges {
    /** Cosine of the angle up to which a track block counts as running along an edge; 45 degrees do not. */
    private static final double SAME_DIRECTION = 0.8;

    private TrackEdges() {}

    /** Edges have one material. They get the new one as soon as no block of the old one is left along them. */
    static void blockReplaced(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof ITrackBlock track))
            return;
        for (Vec3 axis : track.getTrackAxes(level, pos, state))
            for (AxisDirection side : AxisDirection.values()) { // a crossing has an edge on each side
                TrackGraphLocation location = TrackGraphHelper.getGraphLocationAt(level, pos, side, axis);
                if (location == null)
                    continue;
                TrackNode node1 = location.graph.locateNode(location.edge.getFirst());
                TrackNode node2 = location.graph.locateNode(location.edge.getSecond());
                TrackEdge edge = node1 == null || node2 == null ? null : location.graph.getConnection(Couple.create(node1, node2));
                if (edge != null && !edge.isTurn() && !edge.isInterDimensional() && edge.getTrackMaterial() != track.getMaterial()
                        && isFreeOf(level, edge, edge.getTrackMaterial()))
                    setMaterial(location.graph, edge, track.getMaterial());
            }
    }

    /** A curve is an edge of its own. To be called when all of it has the new material. */
    public static void curveReplaced(ServerLevel level, BezierConnection curve) {
        TrackNodeLocation start = node(level, curve, true), end = node(level, curve, false);
        for (TrackGraph graph : Create.RAILWAYS.trackNetworks.values()) {
            TrackNode node1 = graph.locateNode(start), node2 = graph.locateNode(end);
            TrackEdge edge = node1 == null || node2 == null ? null : graph.getConnection(Couple.create(node1, node2));
            if (edge != null && edge.isTurn())
                setMaterial(graph, edge, curve.getMaterial());
        }
    }

    private static TrackNodeLocation node(ServerLevel level, BezierConnection curve, boolean first) {
        TrackNodeLocation location = new TrackNodeLocation(curve.starts.get(first)).in(level);
        if (curve.smoothing != null)
            location.yOffsetPixels = curve.smoothing.get(first);
        return location;
    }

    private static void setMaterial(TrackGraph graph, TrackEdge edge, TrackMaterial material) {
        TrackEdge back = graph.getConnection(Couple.create(edge.node2, edge.node1));
        for (TrackEdge e : back == null ? new TrackEdge[] { edge } : new TrackEdge[] { edge, back }) {
            ((TrackEdgeAccessor) e).ccslopes$setTrackMaterial(material);
            if (e.isTurn())
                e.getTurn().setMaterial(material);
        }
        graph.markDirty();
    }

    /** False as long as a block has the material, or some of the edge is not loaded or not found. */
    private static boolean isFreeOf(ServerLevel level, TrackEdge edge, TrackMaterial material) {
        Predicate<BlockPos> other = pos -> pos != null
                && ((ITrackBlock) level.getBlockState(pos).getBlock()).getMaterial() != material;
        // half blocks, looked at in their middle: diagonal track touches other blocks at the corners
        int steps = Math.max(1, (int) Math.round(edge.getLength() * 2));
        for (int i = 0; i < steps; i++)
            if (!other.test(trackAt(level, edge, (i + 0.5) / steps)))
                return false;
        return true;
    }

    /**
     * The track block a straight edge passes at the given point, or null if there is none or it is not loaded.
     *
     * @param t from 0 at the start of the edge to 1 at its end
     */
    @Nullable
    public static BlockPos trackAt(ServerLevel level, TrackEdge edge, double t) {
        Vec3 point = edge.getPosition(null, t), direction = edge.getDirection(true);
        // next to a slope Create tilts the track a bit, then it can be above or below its block
        for (double dy : new double[] { 0.01, 0.5, -0.5 }) {
            BlockPos pos = BlockPos.containing(point.x, point.y + dy, point.z);
            if (!level.isLoaded(pos))
                return null;
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof ITrackBlock track && track.getTrackAxes(level, pos, state).stream()
                    .anyMatch(axis -> Math.abs(axis.normalize().dot(direction)) > SAME_DIRECTION))
                return pos;
        }
        return null;
    }
}
