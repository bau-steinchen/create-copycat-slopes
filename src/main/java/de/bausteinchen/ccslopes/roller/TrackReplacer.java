package de.bausteinchen.ccslopes.roller;

import java.util.List;
import java.util.Objects;

import org.jetbrains.annotations.Nullable;

import com.simibubi.create.content.contraptions.actors.roller.RollerBlock;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.logistics.filter.FilterItemStack;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.ITrackBlock;
import com.simibubi.create.content.trains.track.TrackMaterial;
import com.simibubi.create.foundation.item.ItemHelper;

import de.bausteinchen.ccslopes.convert.TrackConversion;
import de.bausteinchen.ccslopes.convert.TrackEdges;
import de.bausteinchen.ccslopes.convert.TrackSwap;
import de.bausteinchen.ccslopes.geometry.Vec3d;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;

/** Replaces the track below a roller on a train, paid from the storage of its carriage. */
public final class TrackReplacer {
    /** Where the roller last touched the track, in the roller's own saved data. */
    private static final String LAST_CONTACT = "ccslopes_last_contact";
    /** Track to look at behind and ahead of the roller: the longest gap plus some room for bends and bogeys. */
    private static final double REACH = RollerPath.MAX_GAP + 4;
    private static final double SAMPLE_STEP = 0.1;
    /** How far a roller may be off the track, for curves where the carriage cuts the corner. */
    private static final double MAX_OFFSET = 3;

    private TrackReplacer() {}

    /**
     * To be called whenever the roller has moved on by about a block or more.
     *
     * @param curves   convert curves piece by piece
     * @param straight replace track blocks, see {@link TrackSwap}
     */
    public static void replaceBelow(MovementContext context, TrackMaterial target, boolean curves, boolean straight) {
        if (!(context.world instanceof ServerLevel level) || context.position == null)
            return;
        List<RollerTrack.Piece> pieces = RollerTrack.pieces(context, REACH, REACH);
        RollerPath path = new RollerPath();
        for (int i = 0; i < pieces.size(); i++) {
            TrackEdge edge = pieces.get(i).edge();
            if (edge.node1.getLocation().dimension != level.dimension())
                continue;
            double length = edge.getLength(), from = pieces.get(i).from(), to = pieces.get(i).to();
            int steps = Math.max(1, (int) Math.ceil((to - from) / SAMPLE_STEP));
            for (int s = 0; s <= steps; s++) {
                double t = length == 0 ? 0 : (from + (to - from) * s / steps) / length;
                path.add(new RollerPath.Sample(i, t, vec(edge.getPosition(null, t))));
            }
        }

        boolean alongX = context.state.getValue(RollerBlock.FACING).getAxis() == Axis.X;
        double sideways = Math.abs(alongX ? context.localPos.getZ() : context.localPos.getX());
        RollerPath.Sample contact = path.closest(vec(context.position), sideways + MAX_OFFSET);
        Vec3d last = lastContact(context.data);
        // A train has no graph for a moment while Steam 'n' Rails replaces straight track. The last contact stays, so the next
        // visit catches up; if the train is somewhere else by then, the path sees that as a jump.
        if (contact == null)
            return;
        // keep the old one while the line is interrupted, so that a later visit can catch up
        if (!path.interrupted(contact, last))
            saveContact(context.data, contact.pos());

        List<RollerPath.Sample> passed = path.passed(contact, last);
        for (int start = 0, end; start < passed.size(); start = end) {
            TrackEdge edge = pieces.get(passed.get(start).piece()).edge();
            end = start + 1;
            while (end < passed.size() && pieces.get(passed.get(end).piece()).edge() == edge)
                end++;
            if (!edge.isTurn() && straight)
                passed.subList(start, end).stream().map(sample -> TrackEdges.trackAt(level, edge, sample.t()))
                        .filter(Objects::nonNull).distinct().forEach(pos -> replaceBlock(context, level, pos, target));
            else if (edge.isTurn() && curves)
                convert(context, level, edge.getTurn(), passed.subList(start, end), target);
        }
    }

    /** Replaces one track block if that is possible without interrupting the line and there is a track to pay with. */
    public static void replaceBlock(MovementContext context, ServerLevel level, BlockPos pos, TrackMaterial target) {
        if (!TrackSwap.isPossible(level, pos, target.getBlock()) || take(context, 1) == 0)
            return;
        TrackMaterial replaced = ((ITrackBlock) level.getBlockState(pos).getBlock()).getMaterial();
        if (TrackSwap.swap(level, pos, target.getBlock()))
            ReplacedTracks.giveBack(context, replaced, 1);
        else
            ReplacedTracks.store(context, target, 1); // not used after all
    }

    /** The graph has its own copy of the curve that starts at the same end, but the state is on the one in the world. */
    private static void convert(MovementContext context, ServerLevel level, BezierConnection turn,
            List<RollerPath.Sample> passed, TrackMaterial target) {
        int count = turn.getSegmentCount();
        int[] segments = passed.stream()
                .mapToInt(sample -> RollerPath.segmentAt(sample.t(), count, turn::getSegmentT)).distinct().toArray();
        BlockPos from = turn.bePositions.getFirst(), to = turn.getKey();
        BezierConnection curve = TrackConversion.curve(level, from, to);
        if (curve == null)
            return;
        // read first: a finished curve already has the new material
        TrackMaterial replaced = curve.getMaterial();
        int converted = TrackConversion.convertSegments(level, from, to, target, segments, needed -> take(context, needed));
        ReplacedTracks.giveBack(context, replaced, converted);
    }

    /** Same source as Steam 'n' Rails: what matches the roller's filter in the storage of the carriage. */
    private static int take(MovementContext context, int needed) {
        IItemHandler items = context.contraption.getStorage().getMountedItems();
        FilterItemStack filter = context.getFilterFromBE();
        int taken = 0;
        while (taken < needed
                && !ItemHelper.extract(items, stack -> filter.test(context.world, stack), 1, false).isEmpty())
            taken++;
        return taken;
    }

    @Nullable
    private static Vec3d lastContact(CompoundTag data) {
        if (!data.contains(LAST_CONTACT))
            return null;
        CompoundTag tag = data.getCompound(LAST_CONTACT);
        return new Vec3d(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"));
    }

    private static void saveContact(CompoundTag data, Vec3d pos) {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("X", pos.x());
        tag.putDouble("Y", pos.y());
        tag.putDouble("Z", pos.z());
        data.put(LAST_CONTACT, tag);
    }

    private static Vec3d vec(Vec3 v) {
        return new Vec3d(v.x, v.y, v.z);
    }
}
