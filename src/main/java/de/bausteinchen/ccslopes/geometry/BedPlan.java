package de.bausteinchen.ccslopes.geometry;

import java.util.List;

/**
 * Result of {@link BedPlanner#plan}: cells in canonical order plus some statistics for the info line.
 *
 * @param obstacles solid blocks above the bed and below the rails ({@link BedCell.Role#OBSTACLE}); never part of
 *                  {@link #cells()}, so they are neither exported nor counted as bed blocks
 */
public record BedPlan(List<BedCell> cells, List<BedCell> obstacles, double length, double heightDifference,
                      double horizontalDistance, int ungroundedColumns) {

    public double slopePercent() {
        return horizontalDistance < 1e-6 ? 0 : Math.abs(heightDifference) / horizontalDistance * 100;
    }

    public long count(BedCell.Role role) {
        return cells.stream().filter(c -> c.role() == role).count();
    }

    public long layerCount() {
        return cells.stream().filter(c -> !c.isFull()).count();
    }

    public long fullCount() {
        return cells.stream().filter(BedCell::isFull).count();
    }

    public long blockedCount() {
        return cells.stream().filter(BedCell::blocked).count();
    }

    /**
     * Every real block that has to go before the bed can be built: solid blocks inside bed cells (the
     * Schematicannon skips those unless it may replace solid blocks with non-full ones) and the
     * {@link #obstacles()} above the bed. Subgrade cells are never solid, so they never show up here.
     */
    public List<BedCell> toClear() {
        List<BedCell> out = new java.util.ArrayList<>();
        for (BedCell c : cells)
            if (c.blocked() && c.role() != BedCell.Role.SUBGRADE)
                out.add(c);
        out.addAll(obstacles);
        return out;
    }

    public int[] bounds() {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BedCell c : cells) {
            minX = Math.min(minX, c.x()); minY = Math.min(minY, c.y()); minZ = Math.min(minZ, c.z());
            maxX = Math.max(maxX, c.x()); maxY = Math.max(maxY, c.y()); maxZ = Math.max(maxZ, c.z());
        }
        return new int[] {minX, minY, minZ, maxX, maxY, maxZ};
    }
}
