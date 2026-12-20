package de.bausteinchen.ccslopes.geometry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Turns a track path into bed cells: height field, 1/8 quantisation, bed depth and optional subgrade.
 * The result is deterministic and sorted, so client preview and server export are identical.
 */
public final class BedPlanner {
    private static final double EPS = 1e-6;
    /** How far the height may be moved to make an end column a full block (in blocks). */
    static final double END_SNAP = 0.25;
    /** Height of sleepers and rails above the sleeper underside (in blocks); blocks reaching into it are in the way. */
    static final double RAIL_HEIGHT = 0.25;

    private BedPlanner() {}

    /** Sort order: along the track, then left to right, then top to bottom. */
    public static final Comparator<BedCell> ORDER = Comparator
            .comparingDouble(BedCell::t)
            .thenComparingDouble(BedCell::lateral)
            .thenComparing(Comparator.comparingInt(BedCell::y).reversed())
            .thenComparingInt(BedCell::x)
            .thenComparingInt(BedCell::z);

    public static BedPlan plan(TrackPath path, BedSettings settings, WorldProbe world) {
        HeightField field = CurveSampler.sample(path, settings);
        List<BedCell> cells = new ArrayList<>();
        List<BedCell> obstacles = new ArrayList<>();
        double clearance = settings.clearancePx() / 16d;
        int ungrounded = 0;

        Vec3d start = path.position(0), end = path.position(1);
        Vec3d startDir = horizontal(path.tangent(0)), endDir = horizontal(path.tangent(1)).scale(-1);

        for (HeightField.Column c : field.columns()) {
            double top = Math.floor(c.minY * 8 + EPS) / 8d;
            // First and last block of the bed are always full blocks, flush with the track blocks they meet.
            // Without this the conservative sampling can leave 7/8 layers there, a small hollow before the rise.
            if (isEndColumn(c, start, startDir) || isEndColumn(c, end, endDir)) {
                double whole = Math.round(c.minY);
                if (Math.abs(whole - c.minY) <= END_SNAP)
                    top = whole;
            }
            int base = (int) Math.floor(top + EPS);
            int layers = (int) Math.round((top - base) * 8);

            int topY;
            int topLayers;
            if (layers > 0) {
                topY = base;
                topLayers = layers;
            } else {
                topY = base - 1;
                topLayers = 8;
            }

            // Everything solid between the bed top and the rails is in the way, e.g. dirt a roller paved before.
            // Tracks are left alone; whether a block may really be removed is decided by the server.
            int railTop = (int) Math.floor(c.minY + clearance + RAIL_HEIGHT + EPS);
            for (int y = topY + 1; y <= railTop; y++)
                if (world.probe(c.x, y, c.z) == WorldProbe.Kind.SOLID)
                    obstacles.add(new BedCell(c.x, y, c.z, 8, BedCell.Role.OBSTACLE, c.t, c.lateral, true, false));

            int lowest = Integer.MAX_VALUE;
            for (int i = 0; i <= settings.bedDepth(); i++) {
                int y = topY - i;
                WorldProbe.Kind kind = world.probe(c.x, y, c.z);
                lowest = y;
                if (kind == WorldProbe.Kind.TRACK)
                    continue;
                cells.add(new BedCell(c.x, y, c.z, i == 0 ? topLayers : 8, i == 0 ? BedCell.Role.TOP : BedCell.Role.BED,
                        c.t, c.lateral, kind == WorldProbe.Kind.SOLID, true));
            }

            if (settings.subgrade() && lowest != Integer.MAX_VALUE) {
                List<BedCell> column = new ArrayList<>();
                boolean grounded = false;
                int y = lowest - 1;
                for (int i = 0; i < settings.subgradeDepth(); i++, y--) {
                    WorldProbe.Kind kind = world.probe(c.x, y, c.z);
                    if (kind != WorldProbe.Kind.REPLACEABLE) {
                        grounded = true;
                        break;
                    }
                    column.add(new BedCell(c.x, y, c.z, 8, BedCell.Role.SUBGRADE, c.t, c.lateral, false, false));
                }
                if (!grounded)
                    grounded = world.probe(c.x, y, c.z) != WorldProbe.Kind.REPLACEABLE;
                if (!grounded)
                    ungrounded++;
                for (BedCell s : column)
                    cells.add(new BedCell(s.x(), s.y(), s.z(), 8, BedCell.Role.SUBGRADE, s.t(), s.lateral(), false, grounded));
            }
        }

        cells.sort(ORDER);
        obstacles.sort(ORDER);
        Vec3d a = path.position(0), b = path.position(1);
        return new BedPlan(cells, obstacles, path.length(), b.y() - a.y(), a.horizontalDistance(b), ungrounded);
    }

    private static Vec3d horizontal(Vec3d v) {
        return new Vec3d(v.x(), 0, v.z()).normalize();
    }

    /** Column whose centre lies within the first block along the track, measured from one end inwards. */
    private static boolean isEndColumn(HeightField.Column c, Vec3d endPoint, Vec3d inwards) {
        if (inwards.length() < 0.5)
            return false;
        Vec3d centre = new Vec3d(c.x + 0.5, endPoint.y(), c.z + 0.5);
        double along = centre.sub(endPoint).dot(inwards);
        return along > -0.5 && along < 1.0;
    }
}
