package de.bausteinchen.ccslopes;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server limits, synced to clients so the menu can show them. */
public final class CCSConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue MAX_BED_WIDTH;
    public static final ModConfigSpec.IntValue MAX_BLOCKS;
    public static final ModConfigSpec.IntValue MAX_REACH;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        MAX_BED_WIDTH = b.comment("Maximum bed width in blocks that players may choose (1-9).")
                .defineInRange("maxBedWidth", 9, 1, 9);
        MAX_BLOCKS = b.comment("Maximum number of blocks a generated schematic may contain.")
                .defineInRange("maxBlocks", 32768, 64, 1_000_000);
        MAX_REACH = b.comment("Maximum distance in blocks between player and track when generating.")
                .defineInRange("maxReach", 64, 8, 512);
        SPEC = b.build();
    }

    private CCSConfig() {}

    public static int maxBedWidth() { return SPEC.isLoaded() ? MAX_BED_WIDTH.get() : 9; }
    public static int maxBlocks() { return SPEC.isLoaded() ? MAX_BLOCKS.get() : 32768; }
    public static int maxReach() { return SPEC.isLoaded() ? MAX_REACH.get() : 64; }
}
