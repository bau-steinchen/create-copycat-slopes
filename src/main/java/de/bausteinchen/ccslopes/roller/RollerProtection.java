package de.bausteinchen.ccslopes.roller;

import com.simibubi.create.content.contraptions.actors.roller.RollerBlock;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.decoration.copycat.CopycatBlock;
import com.simibubi.create.content.trains.bogey.StandardBogeyBlock;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageBogey;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.track.BezierConnection;

import de.bausteinchen.ccslopes.CCSConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;

/**
 * Keeps Create's mechanical rollers from tearing down copycat track beds. Used by the roller mixins; what is
 * protected is set by {@link CCSConfig#rollerGuard()}.
 */
public final class RollerProtection {
    /** Height difference (in blocks) between the ends of a track edge above which it counts as sloped. */
    static final double SLOPE_EPSILON = 1e-3;
    private static final String COPYCATS_PLUS = "copycats";
    private static final int TUNNEL_PAVE_ORDINAL = 0;

    private RollerProtection() {}

    /**
     * True if the roller should do nothing at all right now: the guard covers slopes, the roller is in "Tunnel Pave"
     * mode and its track is sloped. Rollers in a fill mode keep working: Create never replaces solid blocks there,
     * and addons such as Create Copycats Roller pave copycat layers in those modes.
     */
    public static boolean pausedOnSlope(MovementContext context) {
        return CCSConfig.rollerGuard().slopes() && isTunnelPave(context) && isOnSlope(context);
    }

    /**
     * True if the roller is set to "Tunnel Pave", the only mode that breaks blocks. Create's {@code RollingMode} is
     * package-private, so this reads the ordinal it stores (0 = TUNNEL_PAVE, 1 = STRAIGHT_FILL, 2 = WIDE_FILL).
     */
    public static boolean isTunnelPave(MovementContext context) {
        return context.blockEntityData.getInt("ScrollValue") == TUNNEL_PAVE_ORDINAL;
    }

    /** True if the roller must leave this block alone: the guard covers copycats and the block is one. */
    public static boolean protectedBlock(BlockState state) {
        return CCSConfig.rollerGuard().copycats() && isCopycat(state);
    }

    /** Create's own copycats and every block of Copycats+. */
    public static boolean isCopycat(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof CopycatBlock)
            return true;
        return COPYCATS_PLUS.equals(BuiltInRegistries.BLOCK.getKey(block).getNamespace());
    }

    /** True if two track ends at these heights make a slope rather than a flat piece or a flat curve. */
    public static boolean isRise(double y1, double y2) {
        return Math.abs(y1 - y2) > SLOPE_EPSILON;
    }

    /** True if the edge climbs: a bezier with ends at different heights, or a block based ramp. */
    public static boolean isSloped(TrackEdge edge) {
        if (edge == null)
            return false;
        if (edge.isTurn()) {
            BezierConnection turn = edge.getTurn();
            return isRise(turn.starts.getFirst().y, turn.starts.getSecond().y);
        }
        return isRise(edge.node1.getLocation().getLocation().y, edge.node2.getLocation().getLocation().y);
    }

    /**
     * True if the track right under the roller is sloped. Walks the same piece of track the roller paves
     * (see Create's {@code RollerMovementBehaviour#createHeightProfileForTracks}). False when the roller is not
     * on a train or the train has no graph.
     */
    public static boolean isOnSlope(MovementContext context) {
        if (context.contraption == null)
            return false;
        if (!(context.contraption.entity instanceof CarriageContraptionEntity cce))
            return false;
        Carriage carriage = cce.getCarriage();
        if (carriage == null)
            return false;
        Train train = carriage.train;
        if (train == null || train.graph == null)
            return false;

        CarriageBogey mainBogey = carriage.bogeys.getFirst();
        if (mainBogey == null)
            return false;
        TravellingPoint point = mainBogey.trailing();
        if (point == null || point.edge == null)
            return false;

        SlopeScout scout = new SlopeScout();
        scout.node1 = point.node1;
        scout.node2 = point.node2;
        scout.edge = point.edge;
        scout.position = point.position;

        Axis axis = Axis.X;
        StructureBlockInfo info = context.contraption.getBlocks().get(BlockPos.ZERO);
        if (info != null && info.state().hasProperty(StandardBogeyBlock.AXIS))
            axis = info.state().getValue(StandardBogeyBlock.AXIS);

        Direction orientation = cce.getInitialOrientation();
        Direction rollerFacing = context.state.getValue(RollerBlock.FACING);
        int step = orientation.getAxisDirection().getStep();
        double lengthWiseOffset = axis.choose(-context.localPos.getX(), 0, context.localPos.getZ()) * step - 1;
        if (rollerFacing == orientation.getClockWise())
            lengthWiseOffset += 1;

        TravellingPoint.ITrackSelector steering = scout.steer(TravellingPoint.SteerDirection.NONE, new Vec3(0, 1, 0));
        TrackGraph graph = train.graph;
        scout.travel(graph, lengthWiseOffset + 1, steering);
        scout.recording = true;
        scout.travel(graph, 2, steering);
        return scout.sloped;
    }

    /** Travelling point that remembers whether it passed over a sloped edge. */
    private static final class SlopeScout extends TravellingPoint {
        boolean recording;
        boolean sloped;

        @Override
        protected Double edgeTraversedFrom(TrackGraph graph, boolean forward, IEdgePointListener edgePointListener,
                ITurnListener turnListener, double prevPos, double totalDistance) {
            if (recording && !edge.isInterDimensional() && isSloped(edge))
                sloped = true;
            return super.edgeTraversedFrom(graph, forward, edgePointListener, turnListener, prevPos, totalDistance);
        }
    }
}
