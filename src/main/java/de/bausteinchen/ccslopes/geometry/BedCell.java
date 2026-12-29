package de.bausteinchen.ccslopes.geometry;

/**
 * One block of the generated bed.
 *
 * @param layers   1..7 for a copycat layer, 8 for a full block; for a half layer cell the higher of its two halves
 * @param blocked  the real world already has a solid block here
 * @param grounded for subgrade cells: whether the column reached solid ground
 * @param halfAxis X or Z for a copycat half layer split along that axis, NONE otherwise
 * @param negLayers layers (0..8) of the half towards the lower coordinate, only for half layer cells
 * @param posLayers layers (0..8) of the half towards the higher coordinate, only for half layer cells
 */
public record BedCell(int x, int y, int z, int layers, Role role, double t, double lateral, boolean blocked,
                      boolean grounded, HalfAxis halfAxis, int negLayers, int posLayers) {
    public enum HalfAxis { NONE, X, Z }

    /** A plain cell (full block or layer). */
    public BedCell(int x, int y, int z, int layers, Role role, double t, double lateral, boolean blocked,
                   boolean grounded) {
        this(x, y, z, layers, role, t, lateral, blocked, grounded, HalfAxis.NONE, layers, layers);
    }

    /** A copycat half layer cell. */
    public static BedCell half(int x, int y, int z, HalfAxis axis, int neg, int pos, Role role, double t,
                               double lateral, boolean blocked) {
        return new BedCell(x, y, z, Math.max(neg, pos), role, t, lateral, blocked, true, axis, neg, pos);
    }

    public boolean isHalf() { return halfAxis != HalfAxis.NONE; }

    public enum Role {
        /** The top-most cell right under the sleepers. */
        TOP,
        /** Full blocks of the bed below the top cell. */
        BED,
        /** Optional filler under the bed down to solid ground. */
        SUBGRADE,
        /**
         * Not part of the bed: a solid block already standing between the bed and the rails (for example dirt a
         * roller paved there). It would stick out of the finished bed, so the planner offers to remove it.
         */
        OBSTACLE
    }

    public boolean isFull() { return !isHalf() && layers >= 8; }
}
