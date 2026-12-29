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
            boolean endColumn = isEndColumn(c, start, startDir) || isEndColumn(c, end, endDir);
            if (endColumn) {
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

            Split split = settings.halfLayers() && !endColumn ? split(c, topY, topLayers) : null;
            if (split != null && split.upper() != null) {
                int y = topY + 1;
                WorldProbe.Kind kind = world.probe(c.x, y, c.z);
                if (kind != WorldProbe.Kind.TRACK)
                    cells.add(BedCell.half(c.x, y, c.z, split.axis(), split.upper()[0], split.upper()[1],
                            BedCell.Role.TOP, c.t, c.lateral, kind == WorldProbe.Kind.SOLID));
            }

            // Everything solid between the bed top and the rails is in the way, e.g. dirt a roller paved before.
            // Tracks are left alone; whether a block may really be removed is decided by the server.
            // The upper half layer cell belongs to the bed, a solid block in it is already marked as blocked there.
            int bedTop = split != null && split.upper() != null ? topY + 1 : topY;
            int railTop = (int) Math.floor(c.minY + clearance + RAIL_HEIGHT + EPS);
            for (int y = bedTop + 1; y <= railTop; y++)
                if (world.probe(c.x, y, c.z) == WorldProbe.Kind.SOLID)
                    obstacles.add(new BedCell(c.x, y, c.z, 8, BedCell.Role.OBSTACLE, c.t, c.lateral, true, false));

            int lowest = Integer.MAX_VALUE;
            for (int i = 0; i <= settings.bedDepth(); i++) {
                int y = topY - i;
                WorldProbe.Kind kind = world.probe(c.x, y, c.z);
                lowest = y;
                if (kind == WorldProbe.Kind.TRACK)
                    continue;
                boolean solid = kind == WorldProbe.Kind.SOLID;
                if (i == 0 && split != null && split.lower()[0] != split.lower()[1])
                    cells.add(BedCell.half(c.x, y, c.z, split.axis(), split.lower()[0], split.lower()[1],
                            BedCell.Role.TOP, c.t, c.lateral, solid));
                else
                    cells.add(new BedCell(c.x, y, c.z, i == 0 ? topLayers : 8, i == 0 ? BedCell.Role.TOP : BedCell.Role.BED,
                            c.t, c.lateral, solid, true));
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

    /**
     * Half layer split of a column's top cell.
     *
     * @param lower layers of the negative and positive half in the top cell (0..8 each)
     * @param upper layers of both halves in the cell above, or null if the higher half stays within the top cell
     */
    record Split(BedCell.HalfAxis axis, int[] lower, int[] upper) {}

    /**
     * Splits a column into two halves along the axis on which its height changes most, so each half can rise as
     * far as the track above that half allows. Null if both halves end up at the same 1/8 step (flat track,
     * flat curves, or slopes too gentle to gain a step within half a block).
     */
    static Split split(HeightField.Column c, int topY, int topLayers) {
        double dx = Math.abs(c.halfMinY(true, false) - c.halfMinY(true, true));
        double dz = Math.abs(c.halfMinY(false, false) - c.halfMinY(false, true));
        boolean alongX = dx >= dz;
        int base8 = topY * 8;
        int neg = Math.max(topLayers, eighths(c.halfMinY(alongX, false)) - base8);
        int pos = Math.max(topLayers, eighths(c.halfMinY(alongX, true)) - base8);
        if (neg == pos)
            return null;
        int[] lower = {Math.min(neg, 8), Math.min(pos, 8)};
        int[] upper = Math.max(neg, pos) > 8 ? new int[] {Math.min(Math.max(neg - 8, 0), 8), Math.min(Math.max(pos - 8, 0), 8)} : null;
        return new Split(alongX ? BedCell.HalfAxis.X : BedCell.HalfAxis.Z, lower, upper);
    }

    /** Height in whole 1/8 steps, rounded down. */
    private static int eighths(double y) {
        return (int) Math.floor(y * 8 + EPS);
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
