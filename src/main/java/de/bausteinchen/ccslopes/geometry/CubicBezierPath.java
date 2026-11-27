package de.bausteinchen.ccslopes.geometry;

/** Generic cubic bezier with interpolated (and re-orthogonalised) up normals. */
public final class CubicBezierPath implements TrackPath {
    private final Vec3d p0, p1, p2, p3, n0, n1;
    private final double length;

    public CubicBezierPath(Vec3d p0, Vec3d p1, Vec3d p2, Vec3d p3, Vec3d n0, Vec3d n1) {
        this.p0 = p0; this.p1 = p1; this.p2 = p2; this.p3 = p3; this.n0 = n0; this.n1 = n1;
        double l = 0;
        Vec3d prev = p0;
        for (int i = 1; i <= 64; i++) {
            Vec3d c = position(i / 64d);
            l += c.sub(prev).length();
            prev = c;
        }
        this.length = l;
    }

    @Override
    public Vec3d position(double t) {
        double u = 1 - t;
        return p0.scale(u * u * u).add(p1.scale(3 * u * u * t)).add(p2.scale(3 * u * t * t)).add(p3.scale(t * t * t));
    }

    @Override
    public Vec3d normal(double t) {
        Vec3d n = n0.scale(1 - t).add(n1.scale(t)).normalize();
        Vec3d tan = tangent(t);
        Vec3d side = tan.cross(n).normalize();
        return side.cross(tan).normalize();
    }

    @Override public double length() { return length; }
}
