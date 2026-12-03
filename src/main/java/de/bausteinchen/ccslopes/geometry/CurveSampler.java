package de.bausteinchen.ccslopes.geometry;

/**
 * Samples the track surface densely along and across the track into a {@link HeightField}.
 * <p>
 * Each sample is lowered by how much the surface can drop within one sample spacing, so the minimum per
 * column is conservative: a layer can never reach into the sleepers, even between two samples.
 */
public final class CurveSampler {
    /** Samples per block along the track. */
    public static final int ALONG = 32;
    /** Samples per block across the track. */
    public static final int ACROSS = 16;

    private CurveSampler() {}

    public static HeightField sample(TrackPath path, BedSettings settings) {
        HeightField field = new HeightField();
        double clearance = settings.clearancePx() / 16d;
        double length = Math.max(path.length(), 1e-3);
        int n = Math.max(2, (int) Math.ceil(length * ALONG));
        // Keep away from the exact end points: they lie on the border of the end track blocks.
        double tEps = 1e-3 / length;
        double[][] intervals = settings.lateralIntervals();
        double spacingAlong = length / n;
        double spacingAcross = 1d / ACROSS;
        for (int i = 0; i <= n; i++) {
            double t = tEps + (1 - 2 * tEps) * i / (double) n;
            Vec3d p = path.position(t);
            Vec3d up = path.normal(t);
            Vec3d tan = path.tangent(t);
            Vec3d right = path.right(t);
            Vec3d base = p.sub(up.scale(clearance));
            // Worst case drop within one sample spacing. The lowered value is offered to every column the
            // sample's footprint touches, so thin slivers of a column between two samples are covered too.
            double drop = spacingAlong * Math.abs(tan.y()) + spacingAcross * Math.abs(right.y());
            Vec3d alongStep = tan.scale(i == 0 || i == n ? 0 : spacingAlong);
            for (double[] iv : intervals) {
                int m = (int) Math.round((iv[1] - iv[0]) * ACROSS);
                double lo = iv[0] + 1e-6, hi = iv[1] - 1e-6;
                for (int j = 0; j < m; j++) {
                    double d = iv[0] + (j + 0.5) / ACROSS;
                    Vec3d q = base.add(right.scale(d));
                    double y = q.y() - drop;
                    field.offer(q.x(), y, q.z(), t, d);
                    for (int sa = -1; sa <= 1; sa += 2)
                        for (int sl = -1; sl <= 1; sl += 2) {
                            double dd = Math.max(lo, Math.min(hi, d + sl * spacingAcross));
                            Vec3d c = base.add(right.scale(dd)).add(alongStep.scale(sa));
                            field.offer(c.x(), y, c.z(), t, d);
                        }
                }
            }
        }
        return field;
    }
}
