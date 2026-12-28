package de.bausteinchen.ccslopes.convert;

import java.util.HashSet;

import org.jetbrains.annotations.Nullable;

import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Gives a track block another material and leaves everything else alone. Normally Create takes a removed track out of
 * its track graph and measures the line anew for the placed one. Trains on that piece lose their destination and stop.
 * Here the line stays the same, so Create does not get to know: the graph with its signals and stations, the block
 * entity and the curves that end there all stay as they are.
 */
public final class TrackSwap {
    /** The swap going on right now. Only written by the server thread; other threads work on other levels. */
    @Nullable
    private static volatile Level activeLevel;
    @Nullable
    private static volatile BlockPos activePos;

    private TrackSwap() {}

    /** For the mixin that keeps Create from reacting: true while exactly this block is being swapped. */
    public static boolean isActive(Level level, BlockPos pos) {
        return level == activeLevel && pos.equals(activePos);
    }

    /**
     * True if the block is an ordinary track of another material that fits. Not for portals, special blocks of other
     * mods and other gauges.
     */
    public static boolean isPossible(ServerLevel level, BlockPos pos, Block newTrack) {
        if (!level.isLoaded(pos))
            return false;
        BlockState old = level.getBlockState(pos);
        if (!(old.getBlock() instanceof TrackBlock oldTrack) || !(newTrack instanceof TrackBlock track)
                || !isSameKind(old, track.withPropertiesOf(old)) || old.getValue(TrackBlock.SHAPE).isPortal()
                || !TrackConversion.canConvert(oldTrack.getMaterial(), track.getMaterial()))
            return false;
        return !old.getValue(TrackBlock.HAS_BE)
                || level.getBlockEntity(pos) instanceof TrackBlockEntity be && be.boundLocation == null
                        && be.isValidBlockState(track.withPropertiesOf(old));
    }

    /** Two tracks with the same shape and the same kind of block entity, only the block itself may differ. */
    private static boolean isSameKind(BlockState a, BlockState b) {
        return a.getBlock() instanceof TrackBlock trackA && b.getBlock() instanceof TrackBlock trackB
                && trackA.getBlockEntityType() == trackB.getBlockEntityType()
                && new HashSet<>(a.getProperties()).equals(new HashSet<>(b.getProperties()))
                && a.getValue(TrackBlock.SHAPE) == b.getValue(TrackBlock.SHAPE)
                && a.getValue(TrackBlock.HAS_BE).equals(b.getValue(TrackBlock.HAS_BE));
    }

    /**
     * For clients, which normally drop the block entity together with its curves when the block changes, and have to
     * wait for new data. If the new block can go on with the old one, it stays; the data comes anyway.
     */
    public static boolean keepsBlockEntity(BlockState old, BlockState now, @Nullable BlockEntity be) {
        return old.getBlock() != now.getBlock() && isSameKind(old, now) && old.getValue(TrackBlock.HAS_BE)
                && be instanceof TrackBlockEntity && be.isValidBlockState(now);
    }

    /** Swaps the block if {@link #isPossible}. Items are up to the caller. */
    public static boolean swap(ServerLevel level, BlockPos pos, Block newTrack) {
        if (!isPossible(level, pos, newTrack))
            return false;
        BlockState old = level.getBlockState(pos);
        // A track that was placed just now is not part of the graph yet, Create adds it with this tick
        boolean stillToBeAdded = level.getBlockTicks().hasScheduledTick(pos, old.getBlock());
        activeLevel = level;
        activePos = pos.immutable();
        boolean changed;
        try {
            // no updates for the neighbours: nothing they could react to has changed
            changed = level.setBlock(pos, newTrack.withPropertiesOf(old), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        } finally {
            activeLevel = null;
            activePos = null;
        }
        if (!changed)
            return false;
        if (stillToBeAdded)
            level.scheduleTick(pos, newTrack, 1);
        TrackEdges.blockReplaced(level, pos);
        return true;
    }
}
