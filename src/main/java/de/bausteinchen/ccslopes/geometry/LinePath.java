package de.bausteinchen.ccslopes.geometry;

/** Straight path between two points, used for Create's block based 45 degree ramps and for tests. */
public final class LinePath implements TrackPath {
    private final Vec3d from, to;
    private final Vec3d normal;

    public LinePath(Vec3d from, Vec3d to) {
        this.from = from;
        this.to = to;
        Vec3d dir = to.sub(from).normalize();
        Vec3d side = dir.cross(Vec3d.UP).normalize();
        this.normal = side.cross(dir).normalize();
    }

    @Override public Vec3d position(double t) { return from.add(to.sub(from).scale(t)); }
    @Override public Vec3d normal(double t) { return normal; }
    @Override public double length() { return to.sub(from).length(); }
}
