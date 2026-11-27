package de.bausteinchen.ccslopes.geometry;

import java.util.HashMap;
import java.util.Map;

/** Lowest sleeper-underside height above each block column, plus where on the track it was found. */
public final class HeightField {
    public static final class Column {
        public final int x, z;
        public double minY = Double.POSITIVE_INFINITY;
        public double t;
        public double lateral;

        Column(int x, int z) { this.x = x; this.z = z; }
    }

    private final Map<Long, Column> columns = new HashMap<>();

    public static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    public void offer(double px, double py, double pz, double t, double lateral) {
        int x = (int) Math.floor(px), z = (int) Math.floor(pz);
        Column c = columns.computeIfAbsent(key(x, z), k -> new Column(x, z));
        if (py < c.minY - 1e-9 || (Math.abs(py - c.minY) <= 1e-9 && (t < c.t || (t == c.t && lateral < c.lateral)))) {
            c.minY = py;
            c.t = t;
            c.lateral = lateral;
        }
    }

    public Column get(int x, int z) { return columns.get(key(x, z)); }
    public Iterable<Column> columns() { return columns.values(); }
    public int size() { return columns.size(); }
}
