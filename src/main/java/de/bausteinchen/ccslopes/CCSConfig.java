package de.bausteinchen.ccslopes;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server limits (synced to clients so the menu can show them) and what rollers may do. */
public final class CCSConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue MAX_BED_WIDTH;
    public static final ModConfigSpec.IntValue MAX_BLOCKS;
    public static final ModConfigSpec.IntValue MAX_REACH;
    public static final ModConfigSpec.EnumValue<RollerGuard> ROLLER_GUARD;
    public static final ModConfigSpec.BooleanValue PIECEWISE_TRACK_REPLACE;
    public static final ModConfigSpec.BooleanValue RETURN_REPLACED_TRACKS;
    public static final ModConfigSpec.BooleanValue SMOOTH_TRACK_REPLACE;

    /** What the roller guard protects. */
    public enum RollerGuard {
        /** Rollers behave as in Create. */
        OFF,
        /** Rollers in "Tunnel Pave" mode are switched off completely while they run over sloped track. */
        SLOPES,
        /** Rollers never break copycat blocks, on any track. */
        COPYCATS,
        /** Both of the above. */
        BOTH;

        public boolean slopes() { return this == SLOPES || this == BOTH; }
        public boolean copycats() { return this == COPYCATS || this == BOTH; }
    }

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        MAX_BED_WIDTH = b.comment("Maximum bed width in blocks that players may choose (1-9).")
                .defineInRange("maxBedWidth", 9, 1, 9);
        MAX_BLOCKS = b.comment("Maximum number of blocks a generated schematic may contain.")
                .defineInRange("maxBlocks", 32768, 64, 1_000_000);
        MAX_REACH = b.comment("Maximum distance in blocks between player and track when generating.")
                .defineInRange("maxReach", 64, 8, 512);
        ROLLER_GUARD = b.comment("Keeps Create's mechanical rollers on trains from tearing down copycat track beds.",
                        "SLOPES: rollers in Tunnel Pave mode switch off completely (no breaking, no paving) while on sloped track.",
                        "Rollers in Straight Fill or Wide Fill keep working (needed by Create Copycats Roller).",
                        "COPYCATS: rollers never break copycat blocks. BOTH: both. OFF: rollers work as in Create.")
                .defineEnum("rollerGuard", RollerGuard.BOTH);
        PIECEWISE_TRACK_REPLACE = b.comment("Needs Steam 'n' Rails: rollers in its \"Replace Tracks\" mode convert curves and slopes bit by bit,",
                        "only below the roller and for one track per block. false: the whole curve at once, as in Steam 'n' Rails.")
                .define("piecewiseTrackReplace", true);
        RETURN_REPLACED_TRACKS = b.comment("Needs Steam 'n' Rails: rollers in its \"Replace Tracks\" mode put the old tracks into the storage of their carriage.",
                        "What does not fit is dropped at the roller. false: the old tracks are gone, as in Steam 'n' Rails.")
                .define("returnReplacedTracks", true);
        SMOOTH_TRACK_REPLACE = b.comment("Needs Steam 'n' Rails: rollers in its \"Replace Tracks\" mode replace straight track without interrupting the line,",
                        "so trains do not stop or lose their destination. false: Steam 'n' Rails replaces straight track itself.")
                .define("smoothTrackReplace", true);
        SPEC = b.build();
    }

    private CCSConfig() {}

    public static int maxBedWidth() { return SPEC.isLoaded() ? MAX_BED_WIDTH.get() : 9; }
    public static int maxBlocks() { return SPEC.isLoaded() ? MAX_BLOCKS.get() : 32768; }
    public static int maxReach() { return SPEC.isLoaded() ? MAX_REACH.get() : 64; }
    public static RollerGuard rollerGuard() { return SPEC.isLoaded() ? ROLLER_GUARD.get() : RollerGuard.BOTH; }
    public static boolean piecewiseTrackReplace() { return !SPEC.isLoaded() || PIECEWISE_TRACK_REPLACE.get(); }
    public static boolean returnReplacedTracks() { return !SPEC.isLoaded() || RETURN_REPLACED_TRACKS.get(); }
    public static boolean smoothTrackReplace() { return !SPEC.isLoaded() || SMOOTH_TRACK_REPLACE.get(); }
}
