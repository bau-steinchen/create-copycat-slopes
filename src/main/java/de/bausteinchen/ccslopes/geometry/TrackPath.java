package de.bausteinchen.ccslopes.geometry;

/**
 * A track centre line parametrised over t in [0, 1]. The position is the reference height of the track,
 * i.e. the underside of the sleepers (for a flat Create track this is the floor of the track block).
 */
public interface TrackPath {
    Vec3d position(double t);

    /** Up vector of the track cross-section (perpendicular to the tangent, includes banking). */
    Vec3d normal(double t);

    double length();

    default Vec3d tangent(double t) {
        double e = 1e-4;
        double a = Math.max(0, t - e), b = Math.min(1, t + e);
        return position(b).sub(position(a)).normalize();
    }

    /** Sideways direction pointing to the right when looking along the path. */
    default Vec3d right(double t) {
        Vec3d tan = tangent(t);
        Vec3d r = tan.cross(normal(t)).normalize();
        if (r.length() < 0.5) // degenerate normal fallback
            r = tan.cross(Vec3d.UP).normalize();
        return r;
    }
}
