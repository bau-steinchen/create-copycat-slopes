package de.bausteinchen.ccslopes.geometry;

/**
 * One block of the generated bed.
 *
 * @param layers   1..7 for a copycat layer, 8 for a full block
 * @param blocked  the real world already has a solid block here
 * @param grounded for subgrade cells: whether the column reached solid ground
 */
public record BedCell(int x, int y, int z, int layers, Role role, double t, double lateral, boolean blocked,
                      boolean grounded) {
    public enum Role {
        /** The top-most cell right under the sleepers. */
        TOP,
        /** Full blocks of the bed below the top cell. */
        BED,
        /** Optional filler under the bed down to solid ground. */
        SUBGRADE
    }

    public boolean isFull() { return layers >= 8; }
}
