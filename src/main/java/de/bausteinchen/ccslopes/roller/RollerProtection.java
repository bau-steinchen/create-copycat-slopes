package de.bausteinchen.ccslopes.roller;

import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.decoration.copycat.CopycatBlock;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.track.BezierConnection;

import de.bausteinchen.ccslopes.CCSConfig;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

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
     * True if the track right under the roller is sloped. Looks at the same piece of track the roller paves
     * (see Create's {@code RollerMovementBehaviour#createHeightProfileForTracks}). False when the roller is not
     * on a train or the train has no graph.
     */
    public static boolean isOnSlope(MovementContext context) {
        return RollerTrack.pieces(context, 0, 2).stream().anyMatch(piece -> isSloped(piece.edge()));
    }
}
