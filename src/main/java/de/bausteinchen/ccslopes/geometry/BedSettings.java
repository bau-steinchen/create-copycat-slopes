package de.bausteinchen.ccslopes.geometry;

/** Pure geometry settings of a track bed (no Minecraft types). */
public record BedSettings(
        int bedWidth,          // 1..9 blocks
        int bedOffset,         // -4..4 blocks, lateral shift of the bed
        boolean parallel,
        int spacing,           // 3..16, centre to centre
        int parallelCount,     // 1..3
        Side side,
        boolean fillGap,
        int bedDepth,          // 0..8 full blocks below the top cell
        int clearancePx,       // 0..4 pixels kept free below the sleepers
        boolean subgrade,
        int subgradeDepth,     // 1..32
        boolean halfLayers     // copycat half layers on slopes: two heights per block
) {
    /** Settings without half layers. */
    public BedSettings(int bedWidth, int bedOffset, boolean parallel, int spacing, int parallelCount, Side side,
                       boolean fillGap, int bedDepth, int clearancePx, boolean subgrade, int subgradeDepth) {
        this(bedWidth, bedOffset, parallel, spacing, parallelCount, side, fillGap, bedDepth, clearancePx, subgrade,
                subgradeDepth, false);
    }

    public enum Side { LEFT, RIGHT, BOTH }

    public static BedSettings defaults() {
        return new BedSettings(3, 0, false, 4, 1, Side.RIGHT, true, 1, 0, false, 8, false);
    }

    /** Lateral centre offsets (in blocks, positive = right) of all tracks, main track first. */
    public double[] trackCentres() {
        if (!parallel)
            return new double[] {0};
        int n = Math.max(1, parallelCount);
        double[] out = new double[side == Side.BOTH ? 1 + 2 * n : 1 + n];
        int i = 0;
        out[i++] = 0;
        for (int k = 1; k <= n; k++) {
            if (side == Side.RIGHT || side == Side.BOTH) out[i++] = k * spacing;
            if (side == Side.LEFT || side == Side.BOTH) out[i++] = -k * spacing;
        }
        return out;
    }

    /** Lateral intervals [from, to] (blocks, positive = right) covered by the bed. */
    public double[][] lateralIntervals() {
        double[] centres = trackCentres();
        double half = bedWidth / 2d;
        if (parallel && fillGap) {
            double min = 0, max = 0;
            for (double c : centres) { min = Math.min(min, c); max = Math.max(max, c); }
            return new double[][] {{min - half + bedOffset, max + half + bedOffset}};
        }
        double[][] out = new double[centres.length][];
        for (int i = 0; i < centres.length; i++)
            out[i] = new double[] {centres[i] - half + bedOffset, centres[i] + half + bedOffset};
        return out;
    }
}
