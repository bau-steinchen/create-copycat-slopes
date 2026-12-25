package de.bausteinchen.ccslopes.roller;

import java.util.ArrayList;
import java.util.List;

import com.simibubi.create.content.contraptions.actors.roller.RollerBlock;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.trains.bogey.StandardBogeyBlock;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageBogey;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;

/** Finds the track a roller on a train is running over, along the train's own route through the track graph. */
final class RollerTrack {
    /** Create measures curves only roughly over longer distances, so walk in small steps. */
    private static final double STEP = 1;

    /** Part of a track edge, positions in Create's edge units (0 to the edge length), from &lt;= to. */
    record Piece(TrackEdge edge, double from, double to) {}

    private RollerTrack() {}

    /**
     * The track around the roller in the train's forward direction. Empty when the roller is not on a train or the
     * train has no graph.
     *
     * @param back  blocks to begin before the stretch Create would pave
     * @param ahead blocks to go on from the start of that stretch
     */
    static List<Piece> pieces(MovementContext context, double back, double ahead) {
        if (context.contraption == null || !(context.contraption.entity instanceof CarriageContraptionEntity cce))
            return List.of();
        Carriage carriage = cce.getCarriage();
        if (carriage == null)
            return List.of();
        Train train = carriage.train;
        if (train == null || train.graph == null)
            return List.of();

        CarriageBogey mainBogey = carriage.bogeys.getFirst();
        if (mainBogey == null)
            return List.of();
        TravellingPoint point = mainBogey.trailing();
        if (point == null || point.edge == null)
            return List.of();

        Scout scout = new Scout();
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
        for (double left = back; left > 0; left -= STEP)
            scout.travel(graph, -Math.min(STEP, left), steering);
        scout.recording = true;
        for (double left = back + ahead; left > 0; left -= STEP)
            scout.travel(graph, Math.min(STEP, left), steering);
        return scout.pieces;
    }

    /** Travelling point that remembers which track it passed over. */
    private static final class Scout extends TravellingPoint {
        final List<Piece> pieces = new ArrayList<>();
        boolean recording;

        @Override
        protected Double edgeTraversedFrom(TrackGraph graph, boolean forward, IEdgePointListener edgePointListener,
                ITurnListener turnListener, double prevPos, double totalDistance) {
            if (recording && !edge.isInterDimensional())
                pieces.add(new Piece(edge, prevPos, Math.min(position, edge.getLength())));
            return super.edgeTraversedFrom(graph, forward, edgePointListener, turnListener, prevPos, totalDistance);
        }
    }
}
