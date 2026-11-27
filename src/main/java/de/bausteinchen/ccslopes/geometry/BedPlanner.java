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
        int ungrounded = 0;

        for (HeightField.Column c : field.columns()) {
            double top = Math.floor(c.minY * 8 + EPS) / 8d;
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
        Vec3d a = path.position(0), b = path.position(1);
        return new BedPlan(cells, path.length(), b.y() - a.y(), a.horizontalDistance(b), ungrounded);
    }
}
