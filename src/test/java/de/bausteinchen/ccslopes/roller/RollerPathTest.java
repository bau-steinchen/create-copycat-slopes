package de.bausteinchen.ccslopes.roller;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

import org.junit.jupiter.api.Test;

import de.bausteinchen.ccslopes.convert.PartialConversion;
import de.bausteinchen.ccslopes.geometry.Vec3d;

class RollerPathTest {
    private static final double EPS = 0.051;

    /** Straight track along x from 0 to 20; piece 1 is a "curve" from 5 to 15 with 20 segments. */
    private static RollerPath track() {
        RollerPath path = new RollerPath();
        for (int i = 0; i <= 200; i++) {
            double x = i / 10.0;
            boolean curve = x >= 5 && x <= 15;
            path.add(new RollerPath.Sample(curve ? 1 : x < 5 ? 0 : 2, curve ? (x - 5) / 10 : 0, at(x)));
        }
        return path;
    }

    private static Vec3d at(double x) {
        return new Vec3d(x, 64, 0);
    }

    private static List<RollerPath.Sample> passed(double now, Double last) {
        RollerPath path = track();
        return path.passed(path.closest(at(now), 1), last == null ? null : at(last));
    }

    private static int[] segments(List<RollerPath.Sample> samples, int count) {
        return samples.stream().filter(s -> s.piece() == 1)
                .mapToInt(s -> RollerPath.segmentAt(s.t(), count, i -> (double) i / count)).distinct().toArray();
    }

    private static void assertRange(double first, double last, List<RollerPath.Sample> samples) {
        assertEquals(first, samples.getFirst().pos().x(), EPS);
        assertEquals(last, samples.getLast().pos().x(), EPS);
    }

    @Test
    void firstVisitOnlyCoversTheRollerItself() {
        assertRange(7.5, 8.5, passed(8, null));
    }

    @Test
    void everythingSinceTheLastVisitIsCoveredInTravelOrder() {
        assertRange(5.5, 8.5, passed(8, 6.0));
        assertRange(8.5, 5.5, passed(6, 8.0));
    }

    @Test
    void jumpsAreNotFilled() {
        assertRange(13.5, 14.5, passed(14, 7.0));
        RollerPath path = track();
        // last contact on a parallel track
        assertRange(7.5, 8.5, path.passed(path.closest(at(8), 1), new Vec3d(7, 64, 2)));
    }

    @Test
    void interruptedLineIsToldFromAJump() {
        RollerPath path = track();
        RollerPath.Sample contact = path.closest(at(1), 1);
        assertTrue(path.interrupted(contact, at(-2)), "track behind the start is missing");
        assertFalse(path.interrupted(contact, at(3)), "still connected");
        assertFalse(path.interrupted(contact, at(-8)), "too far away");
        assertFalse(path.interrupted(contact, null), "first visit");
    }

    @Test
    void rollerFarFromTheTrackTouchesNothing() {
        assertNull(track().closest(new Vec3d(8, 64, 5), 3));
        assertEquals(8, track().closest(new Vec3d(8, 63, 2), 3).pos().x(), EPS);
    }

    @Test
    void segmentsFollowUnevenCurveParameters() {
        double[] starts = { 0, 0.1, 0.5, 0.6 };
        assertEquals(0, RollerPath.segmentAt(0, 4, i -> starts[i]));
        assertEquals(1, RollerPath.segmentAt(0.1, 4, i -> starts[i]));
        assertEquals(1, RollerPath.segmentAt(0.49, 4, i -> starts[i]));
        assertEquals(3, RollerPath.segmentAt(0.61, 4, i -> starts[i]));
        assertEquals(3, RollerPath.segmentAt(1, 4, i -> starts[i]));
    }

    /** Any speed, both directions, seen from both ends, odd and even counts: one item per group, no gaps. */
    @Test
    void aFullPassConvertsEveryGroupOnce() {
        for (int count : new int[] { 19, 20, 21 })
            for (double speed : new double[] { 0.3, 1, 2, 5 })
                for (boolean forward : new boolean[] { true, false })
                    for (boolean primary : new boolean[] { true, false }) {
                        PartialConversion state = PartialConversion.start("a:b", PartialConversion.groupCount(count));
                        int paid = 0;
                        Double last = null;
                        for (double way = 0; way <= 20; way += speed) {
                            double x = forward ? way : 20 - way;
                            int[] pending = state.pendingGroups(segments(passed(x, last), count), count, primary);
                            java.util.BitSet groups = new java.util.BitSet();
                            for (int g : pending) groups.set(g);
                            paid += pending.length;
                            state = state.with(groups);
                            last = x;
                        }
                        String run = count + " segments, speed " + speed + ", forward " + forward + ", primary " + primary;
                        assertTrue(state.isComplete(), run + ": " + state);
                        assertEquals(state.groups(), paid, run);
                    }
    }
}
