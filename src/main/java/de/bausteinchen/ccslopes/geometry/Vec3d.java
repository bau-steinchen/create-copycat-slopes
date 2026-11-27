package de.bausteinchen.ccslopes.geometry;

/** Minimal immutable vector, free of Minecraft classes so the geometry stays unit-testable. */
public record Vec3d(double x, double y, double z) {
    public static final Vec3d ZERO = new Vec3d(0, 0, 0);
    public static final Vec3d UP = new Vec3d(0, 1, 0);

    public Vec3d add(Vec3d o) { return new Vec3d(x + o.x, y + o.y, z + o.z); }
    public Vec3d sub(Vec3d o) { return new Vec3d(x - o.x, y - o.y, z - o.z); }
    public Vec3d scale(double s) { return new Vec3d(x * s, y * s, z * s); }
    public double dot(Vec3d o) { return x * o.x + y * o.y + z * o.z; }

    public Vec3d cross(Vec3d o) {
        return new Vec3d(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x);
    }

    public double length() { return Math.sqrt(x * x + y * y + z * z); }

    public Vec3d normalize() {
        double l = length();
        return l < 1e-9 ? ZERO : scale(1 / l);
    }

    public double horizontalDistance(Vec3d o) {
        double dx = x - o.x, dz = z - o.z;
        return Math.sqrt(dx * dx + dz * dz);
    }
}
