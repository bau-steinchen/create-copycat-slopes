package de.bausteinchen.ccslopes.roller;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntToDoubleFunction;

import org.jetbrains.annotations.Nullable;

import de.bausteinchen.ccslopes.geometry.Vec3d;

/**
 * Track near a roller as a list of closely spaced points, in order along the track. Works out which of them the
 * roller has passed. Free of Minecraft classes.
 */
final class RollerPath {
    /** The roller works on this many blocks of track before and behind the point it touches. */
    static final double HALF_WIDTH = 0.5;
    /** Longest gap between two visits, in blocks along the track. Trains move up to 2 blocks per tick. */
    static final double MAX_GAP = 6;
    /** The last touched point has to be on this very track, not just near it. */
    static final double SAME_TRACK = 0.5;

    /** A point on the track: which piece it is on, Create's curve parameter there (0 to 1) and where it is. */
    record Sample(int piece, double t, Vec3d pos) {}

    private final List<Sample> samples = new ArrayList<>();
    private final List<Double> along = new ArrayList<>();

    /** Appends the next point along the track. */
    void add(Sample sample) {
        along.add(samples.isEmpty() ? 0
                : along.getLast() + distance(samples.getLast().pos(), sample.pos()));
        samples.add(sample);
    }

    /** The point of the track closest to the given position, or null if none is within {@code maxDistance}. */
    @Nullable
    Sample closest(Vec3d pos, double maxDistance) {
        int i = closestIndex(pos, maxDistance);
        return i < 0 ? null : samples.get(i);
    }

    private int closestIndex(Vec3d pos, double maxDistance) {
        int best = -1;
        double bestDistance = maxDistance;
        for (int i = 0; i < samples.size(); i++) {
            double d = distance(samples.get(i).pos(), pos);
            if (d <= bestDistance) {
                bestDistance = d;
                best = i;
            }
        }
        return best;
    }

    /**
     * True if the roller was close by at its last visit, but on track that is not connected to this path. That happens
     * for a moment while blocks of the line are being replaced.
     */
    boolean interrupted(Sample contact, @Nullable Vec3d lastContact) {
        return lastContact != null && closestIndex(lastContact, SAME_TRACK) < 0
                && distance(contact.pos(), lastContact) <= MAX_GAP;
    }

    /**
     * The points the roller passed on its way to {@code contact}, in the order it passed them, plus its half width at
     * both ends. Without a last contact on this track, or after a jump, that is just the surroundings of the contact.
     */
    List<Sample> passed(Sample contact, @Nullable Vec3d lastContact) {
        int to = samples.indexOf(contact);
        int from = lastContact == null ? -1 : closestIndex(lastContact, SAME_TRACK);
        if (from < 0 || Math.abs(along.get(to) - along.get(from)) > MAX_GAP)
            from = to;
        double low = Math.min(along.get(from), along.get(to)) - HALF_WIDTH;
        double high = Math.max(along.get(from), along.get(to)) + HALF_WIDTH;
        List<Sample> out = new ArrayList<>();
        for (int i = 0; i < samples.size(); i++)
            if (along.get(i) >= low && along.get(i) <= high)
                out.add(samples.get(i));
        return from > to ? out.reversed() : out;
    }

    /**
     * Segment of a curve at the given curve parameter.
     *
     * @param start curve parameter at which a segment starts, rising with the index
     */
    static int segmentAt(double t, int segments, IntToDoubleFunction start) {
        int segment = 0;
        while (segment < segments - 1 && start.applyAsDouble(segment + 1) <= t)
            segment++;
        return segment;
    }

    private static double distance(Vec3d a, Vec3d b) {
        return a.sub(b).length();
    }
}
