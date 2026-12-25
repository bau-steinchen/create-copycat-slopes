package de.bausteinchen.ccslopes.compat.railways;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.ITrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import com.simibubi.create.content.trains.track.TrackMaterial;

import de.bausteinchen.ccslopes.CCSConfig;
import de.bausteinchen.ccslopes.convert.TrackConversion;
import de.bausteinchen.ccslopes.roller.CurveReplacer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

/**
 * The "Replace Tracks" roller mode of Steam 'n' Rails, narrowed to the piece of curve below the roller. Steam 'n' Rails
 * is optional, so everything here is called from an optional mixin into its {@value #TARGET}.
 */
public final class TrackReplaceHook {
    static final String TARGET = "com.railwayteam.railways.content.roller_extensions.TrackReplacePaver";
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Set by {@link RailwaysMixinPlugin}: true only if both injections are in place. One alone would do harm. */
    static volatile boolean complete;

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
        else
            LOGGER.warn("This version of Steam 'n' Rails is not supported by piecewiseTrackReplace, curves are replaced as a whole");
    }

    private static boolean active() {
        return complete && CCSConfig.piecewiseTrackReplace();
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
        if (active() && newTrack.getBlock() instanceof ITrackBlock track)
            CurveReplacer.replaceBelow(context, track.getMaterial());
    }
}
