package de.bausteinchen.ccslopes.geometry;

import java.util.List;

/** Result of {@link BedPlanner#plan}: cells in canonical order plus some statistics for the info line. */
public record BedPlan(List<BedCell> cells, double length, double heightDifference, double horizontalDistance,
                      int ungroundedColumns) {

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
