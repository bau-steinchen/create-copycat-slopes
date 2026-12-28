package de.bausteinchen.ccslopes.compat.railways;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.ITrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import com.simibubi.create.content.trains.track.TrackMaterial;

import de.bausteinchen.ccslopes.CCSConfig;
import de.bausteinchen.ccslopes.convert.TrackConversion;
import de.bausteinchen.ccslopes.convert.TrackEdges;
import de.bausteinchen.ccslopes.convert.TrackSwap;
import de.bausteinchen.ccslopes.roller.TrackReplacer;
import de.bausteinchen.ccslopes.roller.ReplacedTracks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

/**
 * The "Replace Tracks" roller mode of Steam 'n' Rails, narrowed to the piece of curve below the roller,
 * without interrupting the line, and with the old tracks going back into the train. Steam 'n' Rails
 * is optional, so everything here is called from an optional mixin into its {@value #TARGET}.
 */
public final class TrackReplaceHook {
    static final String TARGET = "com.railwayteam.railways.content.roller_extensions.TrackReplacePaver";
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Set by {@link RailwaysMixinPlugin}: true only if both injections are in place. One alone would do harm. */
    static volatile boolean complete;
    /** Set by {@link RailwaysMixinPlugin}: whether ordinary track blocks can be taken over from Steam 'n' Rails. */
    static volatile boolean smooth;
    /** Set by {@link RailwaysMixinPlugin}: whether replaced blocks and whole curves can be given back. */
    static volatile boolean returnsBlocks, returnsCurves;
    /** Set by {@link RailwaysMixinPlugin}: this version seems to give back tracks itself, so we must not do it too. */
    static volatile boolean railwaysReturns;

    private TrackReplaceHook() {}

    /** Loads the class now, so that a version we do not fit is reported at startup and not in the middle of a game. */
    public static void check(FMLCommonSetupEvent event) {
        if (!ModList.get().isLoaded("railways"))
            return;
        try {
            Class.forName(TARGET, false, TrackReplaceHook.class.getClassLoader());
        } catch (ClassNotFoundException | LinkageError e) {
            LOGGER.debug("Steam 'n' Rails has no {}", TARGET, e);
        }
        if (complete)
            LOGGER.info("Rollers replace curves piece by piece in the \"Replace Tracks\" mode of Steam 'n' Rails");
        if (smooth)
            LOGGER.info("Rollers replace straight track without interrupting the line in the \"Replace Tracks\" mode of Steam 'n' Rails");
        if (railwaysReturns)
            LOGGER.info("Steam 'n' Rails seems to give back replaced tracks itself, returnReplacedTracks only covers what it does not replace itself");

        List<String> missing = new ArrayList<>();
        if (!complete)
            missing.add("piecewiseTrackReplace (curves are replaced as a whole)");
        if (!smooth)
            missing.add("smoothTrackReplace (trains may stop while straight track is replaced)");
        if (!returnsBlocks && !railwaysReturns)
            missing.add("returnReplacedTracks for straight track");
        if (!returnsCurves && !railwaysReturns)
            missing.add("returnReplacedTracks for curves replaced as a whole");
        if (!missing.isEmpty())
            LOGGER.warn("This version of Steam 'n' Rails does not support: {}", String.join(", ", missing));
    }

    private static boolean active() {
        return complete && CCSConfig.piecewiseTrackReplace();
    }

    private static boolean smoothActive() {
        return smooth && CCSConfig.smoothTrackReplace();
    }

    /**
     * Steam 'n' Rails compares this with the new material to see if a curve still has to be replaced. For curves that
     * are converted piece by piece the answer is always the new material, so it leaves them and the items alone.
     */
    public static TrackMaterial materialToCompare(BezierConnection curve, MovementContext context, BlockState newTrack) {
        TrackMaterial material = curve.getMaterial();
        if (!active() || !(newTrack.getBlock() instanceof ITrackBlock track)
                || material != track.getMaterial() && !TrackConversion.handles(curve, track.getMaterial()))
            return material;
        // It may just have replaced the block at the end, and only sends the curve to clients if it replaced that too
        for (BlockPos end : curve.bePositions)
            if (context.world.isLoaded(end) && context.world.getBlockEntity(end) instanceof TrackBlockEntity be)
                be.notifyUpdate();
        return track.getMaterial();
    }

    /**
     * Before Steam 'n' Rails deals with straight track: when it replaces the block at the end of a curve, the curve is
     * missing from the track graph until the next tick, and the roller could not find it.
     */
    public static void beforePave(MovementContext context, BlockState newTrack) {
        if ((active() || smoothActive()) && newTrack.getBlock() instanceof ITrackBlock track)
            TrackReplacer.replaceBelow(context, track.getMaterial(), active(), smoothActive());
    }

    /**
     * Steam 'n' Rails looks at this block to see if it has to be replaced. Usually {@link #beforePave} was faster. If
     * not, for example on another track beside the train, an ordinary block is replaced now, or stays if there are no
     * tracks left. Either way Steam 'n' Rails is told that nothing is left to do.
     */
    public static BlockState stateToReplace(Level level, BlockPos pos, MovementContext context, BlockState newTrack) {
        if (!smoothActive() || !(level instanceof ServerLevel server) || !(newTrack.getBlock() instanceof ITrackBlock track)
                || !TrackSwap.isPossible(server, pos, newTrack.getBlock()))
            return level.getBlockState(pos);
        TrackReplacer.replaceBlock(context, server, pos, track.getMaterial());
        return newTrack;
    }

    /**
     * Replaces a track block, already paid for, and gives back the old one. Curves that end there are not part of it:
     * Steam 'n' Rails takes them off before and puts them back afterwards.
     */
    public static boolean replaceBlock(Level level, BlockPos pos, BlockState newTrack, int flags, MovementContext context) {
        BlockState old = level.getBlockState(pos);
        boolean changed = level.setBlock(pos, newTrack, flags);
        if (changed && !railwaysReturns && old.getBlock() instanceof ITrackBlock oldTrack && !old.is(newTrack.getBlock())
                && level.getBlockState(pos).is(newTrack.getBlock()))
            ReplacedTracks.giveBack(context, oldTrack.getMaterial(), 1);
        return changed;
    }

    /** Replaces a whole curve, already paid for, and gives back what it was made of. */
    public static void replaceCurve(BezierConnection curve, TrackMaterial newMaterial, MovementContext context) {
        // With one end not loaded, Steam 'n' Rails replaces and charges the ends separately; the items exist only once
        BezierConnection otherEnd = context.world instanceof ServerLevel level
                ? TrackConversion.curve(level, curve.getKey(), curve.bePositions.getFirst()) : null;
        boolean alreadyReturned = otherEnd != null && otherEnd.getMaterial() == newMaterial;
        if (!railwaysReturns && !alreadyReturned)
            TrackConversion.forEachItem(curve, (material, count) -> ReplacedTracks.giveBack(context, material, count));
        curve.setMaterial(newMaterial);
        if (context.world instanceof ServerLevel level)
            TrackEdges.curveReplaced(level, curve);
    }
}
