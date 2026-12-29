package de.bausteinchen.ccslopes.geometry;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

class BedPlannerTest {

    private static BedSettings settings(int width, int depth) {
        BedSettings d = BedSettings.defaults();
        return new BedSettings(width, 0, false, d.spacing(), 1, d.side(), true, depth, 0, false, 8);
    }

    /** Height of the sleeper underside at a world point for a straight slope along +x. */
    @Test
    void layersNeverReachIntoTrack() {
        // 8 blocks long, 3 blocks up, along +x through z = 0.5
        TrackPath path = new LinePath(new Vec3d(0, 10, 0.5), new Vec3d(8, 13, 0.5));
        BedPlan plan = BedPlanner.plan(path, settings(3, 0), WorldProbe.ALL_AIR);
        assertFalse(plan.cells().isEmpty());
        for (BedCell c : plan.cells()) {
            double top = c.y() + c.layers() / 8d;
            // lowest track height over this column (the column's lower x edge, clamped to the path)
            double x = Math.max(0, Math.min(8, c.x()));
            double trackY = 10 + 3 * x / 8;
            assertTrue(top <= trackY + 1e-9, "cell " + c + " top " + top + " > track " + trackY);
            // and as close as possible: less than 1/8 below
            assertTrue(trackY - top < 1 / 8d + 1e-9, "cell " + c + " leaves gap " + (trackY - top));
        }
    }

    @Test
    void widthControlsColumns() {
        TrackPath path = new LinePath(new Vec3d(0, 10, 0.5), new Vec3d(8, 12, 0.5));
        for (int w = 1; w <= 9; w += 2) {
            BedPlan plan = BedPlanner.plan(path, settings(w, 0), WorldProbe.ALL_AIR);
            Set<Integer> zs = new HashSet<>();
            plan.cells().forEach(c -> zs.add(c.z()));
            assertEquals(w, zs.size(), "width " + w);
        }
    }

    @Test
    void bedDepthAddsFullBlocks() {
        TrackPath path = new LinePath(new Vec3d(0, 10, 0.5), new Vec3d(8, 12, 0.5));
        BedPlan plan = BedPlanner.plan(path, settings(1, 3), WorldProbe.ALL_AIR);
        Map<Integer, Integer> perColumn = new HashMap<>();
        plan.cells().forEach(c -> perColumn.merge(c.x(), 1, Integer::sum));
        perColumn.values().forEach(n -> assertEquals(4, n));
        plan.cells().stream().filter(c -> c.role() == BedCell.Role.BED).forEach(c -> assertTrue(c.isFull()));
    }

    @Test
    void flatTrackGivesFullBlockBelow() {
        TrackPath path = new LinePath(new Vec3d(0, 64, 0.5), new Vec3d(4, 64, 0.5));
        BedPlan plan = BedPlanner.plan(path, settings(1, 0), WorldProbe.ALL_AIR);
        for (BedCell c : plan.cells()) {
            assertEquals(63, c.y());
            assertEquals(8, c.layers());
        }
    }

    @Test
    void clearanceLowersBed() {
        TrackPath path = new LinePath(new Vec3d(0, 64.5, 0.5), new Vec3d(4, 64.5, 0.5));
        BedSettings s = new BedSettings(1, 0, false, 4, 1, BedSettings.Side.RIGHT, true, 0, 2, false, 8);
        for (BedCell c : BedPlanner.plan(path, s, WorldProbe.ALL_AIR).cells()) {
            assertEquals(64, c.y());
            assertEquals(3, c.layers()); // 0.5 - 2/16 = 0.375 = 3/8
        }
    }

    @Test
    void curvedSlopeStaysBelowTrack() {
        TrackPath path = new CubicBezierPath(new Vec3d(0, 0, 0.5), new Vec3d(6, 1, 0.5), new Vec3d(10, 3, 4),
                new Vec3d(10, 6, 10), Vec3d.UP, Vec3d.UP);
        BedSettings s = settings(3, 0);
        BedPlan plan = BedPlanner.plan(path, s, WorldProbe.ALL_AIR);
        HeightField fine = denseField(path, s);
        for (BedCell c : plan.cells()) {
            HeightField.Column col = fine.get(c.x(), c.z());
            if (col == null) continue;
            assertTrue(c.y() + c.layers() / 8d <= col.minY + 1e-6, "cell above track: " + c);
        }
    }

    @Test
    void bankedTrackFollowsTilt() {
        // banked straight track along +x, right side (towards +z) lower
        Vec3d n = new Vec3d(0, 1, 0.3).normalize();
        TrackPath path = new CubicBezierPath(new Vec3d(0, 10, 0.5), new Vec3d(3, 10, 0.5), new Vec3d(6, 10, 0.5),
                new Vec3d(9, 10, 0.5), n, n);
        BedPlan plan = BedPlanner.plan(path, settings(3, 0), WorldProbe.ALL_AIR);
        double left = plan.cells().stream().filter(c -> c.z() == -1).mapToDouble(c -> c.y() + c.layers() / 8d).max().orElseThrow();
        double right = plan.cells().stream().filter(c -> c.z() == 1).mapToDouble(c -> c.y() + c.layers() / 8d).max().orElseThrow();
        assertTrue(right < left, "right " + right + " left " + left);
    }

    @Test
    void parallelTracksAndGapFill() {
        TrackPath path = new LinePath(new Vec3d(0, 10, 0.5), new Vec3d(8, 12, 0.5));
        BedSettings sep = new BedSettings(3, 0, true, 5, 1, BedSettings.Side.RIGHT, false, 0, 0, false, 8);
        BedSettings fill = new BedSettings(3, 0, true, 5, 1, BedSettings.Side.RIGHT, true, 0, 0, false, 8);
        Set<Integer> zSep = new HashSet<>(), zFill = new HashSet<>();
        BedPlanner.plan(path, sep, WorldProbe.ALL_AIR).cells().forEach(c -> zSep.add(c.z()));
        BedPlanner.plan(path, fill, WorldProbe.ALL_AIR).cells().forEach(c -> zFill.add(c.z()));
        assertEquals(Set.of(-1, 0, 1, 4, 5, 6), zSep);   // right = +z when travelling +x
        assertEquals(8, zFill.size());                    // -1 .. 6
    }

    @Test
    void subgradeFillsAirDownToGround() {
        TrackPath path = new LinePath(new Vec3d(0, 20, 0.5), new Vec3d(4, 20, 0.5));
        BedSettings s = new BedSettings(1, 0, false, 4, 1, BedSettings.Side.RIGHT, true, 0, 0, true, 8);
        // ground at y <= 15 for x < 2, nothing below for x >= 2; water at y 16 counts as replaceable
        WorldProbe world = (x, y, z) -> (x < 2 && y <= 15) ? WorldProbe.Kind.SOLID : WorldProbe.Kind.REPLACEABLE;
        BedPlan plan = BedPlanner.plan(path, s, world);
        List<BedCell> sub = plan.cells().stream().filter(c -> c.role() == BedCell.Role.SUBGRADE).toList();
        for (BedCell c : sub) {
            if (c.x() < 2) {
                assertTrue(c.y() >= 16 && c.y() <= 18, c.toString());
                assertTrue(c.grounded());
            } else {
                assertFalse(c.grounded());
            }
        }
        assertEquals(3 * 2 + 8 * 2, sub.size());
        assertEquals(2, plan.ungroundedColumns());
    }

    @Test
    void solidBlocksAreNeverReplaced() {
        TrackPath path = new LinePath(new Vec3d(0, 20, 0.5), new Vec3d(4, 20, 0.5));
        BedSettings s = new BedSettings(1, 0, false, 4, 1, BedSettings.Side.RIGHT, true, 0, 0, true, 8);
        WorldProbe world = (x, y, z) -> y == 17 ? WorldProbe.Kind.SOLID : WorldProbe.Kind.REPLACEABLE;
        BedPlan plan = BedPlanner.plan(path, s, world);
        assertTrue(plan.cells().stream().noneMatch(c -> c.role() == BedCell.Role.SUBGRADE && c.y() <= 17));
        assertEquals(0, plan.ungroundedColumns());
    }

    @Test
    void trackBlocksAreLeftOut() {
        TrackPath path = new LinePath(new Vec3d(0, 20, 0.5), new Vec3d(4, 20, 0.5));
        WorldProbe world = (x, y, z) -> (x == 0 && y == 19) ? WorldProbe.Kind.TRACK : WorldProbe.Kind.REPLACEABLE;
        BedPlan plan = BedPlanner.plan(path, settings(1, 0), world);
        assertTrue(plan.cells().stream().noneMatch(c -> c.x() == 0 && c.y() == 19));
    }

    @Test
    void planIsDeterministic() {
        TrackPath path = new CubicBezierPath(new Vec3d(0, 0, 0.5), new Vec3d(6, 1, 0.5), new Vec3d(10, 3, 4),
                new Vec3d(10, 6, 10), Vec3d.UP, Vec3d.UP);
        assertEquals(BedPlanner.plan(path, settings(5, 2), WorldProbe.ALL_AIR),
                BedPlanner.plan(path, settings(5, 2), WorldProbe.ALL_AIR));
    }

    @Test
    void endsAreFullBlocks() {
        // flat-ended slope like Create builds it: starts at y 10 going +z, ends 4 higher, flat tangents
        TrackPath path = new CubicBezierPath(new Vec3d(0.5, 10, 1), new Vec3d(0.5, 10, 6), new Vec3d(0.5, 14, 11),
                new Vec3d(0.5, 14, 16), Vec3d.UP, Vec3d.UP);
        BedPlan plan = BedPlanner.plan(path, settings(3, 0), WorldProbe.ALL_AIR);
        for (BedCell c : plan.cells()) {
            if (c.z() == 1) {
                assertEquals(8, c.layers(), "start " + c);
                assertEquals(9, c.y(), "start " + c);
            }
            if (c.z() == 15) {
                assertEquals(8, c.layers(), "end " + c);
                assertEquals(13, c.y(), "end " + c);
            }
        }
        assertTrue(plan.cells().stream().anyMatch(c -> !c.isFull()), "slope should still use layers");
    }

    @Test
    void blocksBetweenBedAndRailsAreObstacles() {
        // 8 blocks long, 3 up; a roller filled everything up to y 12 with dirt before
        TrackPath path = new LinePath(new Vec3d(0, 10, 0.5), new Vec3d(8, 13, 0.5));
        WorldProbe world = (x, y, z) -> y <= 12 ? WorldProbe.Kind.SOLID : WorldProbe.Kind.REPLACEABLE;
        BedPlan plan = BedPlanner.plan(path, settings(3, 0), world);
        assertFalse(plan.obstacles().isEmpty());
        Map<Long, Integer> topOfColumn = new HashMap<>();
        plan.cells().forEach(c -> topOfColumn.merge(HeightField.key(c.x(), c.z()), c.y(), Math::max));
        Set<String> bed = new HashSet<>();
        plan.cells().forEach(c -> bed.add(c.x() + "," + c.y() + "," + c.z()));
        for (BedCell o : plan.obstacles()) {
            assertEquals(BedCell.Role.OBSTACLE, o.role());
            assertTrue(o.y() <= 12, "only real blocks: " + o);
            assertFalse(bed.contains(o.x() + "," + o.y() + "," + o.z()), "never a bed cell: " + o);
            assertTrue(o.y() > topOfColumn.get(HeightField.key(o.x(), o.z())), "above the bed: " + o);
            // the block's underside is below the rails somewhere over its column
            double highestRail = 10 + 3 * Math.min(8, o.x() + 1) / 8d + BedPlanner.RAIL_HEIGHT;
            assertTrue(o.y() < highestRail, "below the rails: " + o);
        }
        // dirt inside the bed is not an obstacle but still has to go before the bed can be built
        assertTrue(plan.toClear().containsAll(plan.obstacles()));
        assertTrue(plan.toClear().stream().anyMatch(c -> c.role() == BedCell.Role.TOP && c.blocked()));
        assertTrue(plan.toClear().stream().allMatch(c -> c.blocked() && c.role() != BedCell.Role.SUBGRADE));
    }

    @Test
    void noObstaclesInAirOrOnTracks() {
        TrackPath path = new LinePath(new Vec3d(0, 10, 0.5), new Vec3d(8, 13, 0.5));
        assertTrue(BedPlanner.plan(path, settings(3, 0), WorldProbe.ALL_AIR).obstacles().isEmpty());
        WorldProbe tracks = (x, y, z) -> y >= 10 ? WorldProbe.Kind.TRACK : WorldProbe.Kind.SOLID;
        assertTrue(BedPlanner.plan(path, settings(3, 0), tracks).obstacles().isEmpty());
    }

    @Test
    void flatTrackObstacleOnlyInTrackBlock() {
        TrackPath path = new LinePath(new Vec3d(0, 64, 0.5), new Vec3d(4, 64, 0.5));
        WorldProbe world = (x, y, z) -> WorldProbe.Kind.SOLID;
        BedPlan plan = BedPlanner.plan(path, settings(1, 0), world);
        assertFalse(plan.obstacles().isEmpty());
        plan.obstacles().forEach(o -> assertEquals(64, o.y(), o.toString()));
    }

    /** The upper half layer cell is part of the bed: a block in it is blocked there, not listed again as an obstacle. */
    @Test
    void halfLayerCellsAreNeverObstacles() {
        TrackPath path = new LinePath(new Vec3d(0, 10, 0.5), new Vec3d(8, 13, 0.5));
        WorldProbe world = (x, y, z) -> y <= 13 ? WorldProbe.Kind.SOLID : WorldProbe.Kind.REPLACEABLE;
        BedPlan plan = BedPlanner.plan(path, halfSettings(3), world);
        assertTrue(plan.cells().stream().anyMatch(BedCell::isHalf), "no half layers");
        assertFalse(plan.obstacles().isEmpty());
        Set<String> seen = new HashSet<>();
        for (BedCell c : plan.toClear())
            assertTrue(seen.add(c.x() + "," + c.y() + "," + c.z()), "listed twice: " + c);
    }

    private static HeightField denseField(TrackPath path, BedSettings s) {
        HeightField f = new HeightField();
        int n = 4000;
        for (double[] iv : s.lateralIntervals())
            for (int i = 0; i <= n; i++) {
                double t = i / (double) n;
                for (double d = iv[0] + 1e-6; d < iv[1]; d += 1 / 64d) {
                    Vec3d q = path.position(t).add(path.right(t).scale(d));
                    f.offer(q.x(), q.y(), q.z(), t, d);
                }
            }
        return f;
    }

    private static BedSettings halfSettings(int width) {
        BedSettings d = BedSettings.defaults();
        return new BedSettings(width, 0, false, d.spacing(), 1, d.side(), true, 0, 0, false, 8, true);
    }

    /** Half layers on a slope along +x: split along X, the upper half higher, and never reaching into the track. */
    @Test
    void halfLayersFollowSlopeAlongX() {
        TrackPath path = new LinePath(new Vec3d(0, 10, 0.5), new Vec3d(8, 13, 0.5));
        BedPlan plan = BedPlanner.plan(path, halfSettings(1), WorldProbe.ALL_AIR);
        long halves = plan.cells().stream().filter(BedCell::isHalf).count();
        assertTrue(halves > 0, "no half layers on a slope");
        for (BedCell c : plan.cells()) {
            if (!c.isHalf()) continue;
            assertEquals(BedCell.HalfAxis.X, c.halfAxis(), "axis of " + c);
            assertTrue(c.posLayers() >= c.negLayers(), "rising +x but lower positive half: " + c);
            assertNotEquals(c.negLayers(), c.posLayers(), "split without difference: " + c);
            checkUnderTrack(c.y() + c.negLayers() / 8d, c.x(), c);
            checkUnderTrack(c.y() + c.posLayers() / 8d, c.x() + 0.5, c);
        }
    }

    /** Half layers never end lower than plain layers would. */
    @Test
    void halfLayersAreNeverLower() {
        TrackPath path = new LinePath(new Vec3d(0, 10, 0.5), new Vec3d(8, 13, 0.5));
        Map<Integer, Double> plain = new HashMap<>(), half = new HashMap<>();
        for (BedCell c : BedPlanner.plan(path, settings(1, 0), WorldProbe.ALL_AIR).cells())
            plain.merge(c.x(), c.y() + c.layers() / 8d, Math::max);
        for (BedCell c : BedPlanner.plan(path, halfSettings(1), WorldProbe.ALL_AIR).cells())
            half.merge(c.x(), c.y() + Math.min(c.negLayers(), c.posLayers()) / 8d , Math::max);
        plain.forEach((x, top) -> assertTrue(half.get(x) >= top - 1e-9, "column " + x + " lower with half layers"));
    }

    @Test
    void halfLayersAlongZ() {
        TrackPath path = new LinePath(new Vec3d(0.5, 10, 0), new Vec3d(0.5, 13, 8));
        BedPlan plan = BedPlanner.plan(path, halfSettings(1), WorldProbe.ALL_AIR);
        assertTrue(plan.cells().stream().anyMatch(BedCell::isHalf), "no half layers");
        plan.cells().stream().filter(BedCell::isHalf).forEach(c -> assertEquals(BedCell.HalfAxis.Z, c.halfAxis()));
    }

    @Test
    void noHalfLayersOnFlatTrack() {
        TrackPath path = new LinePath(new Vec3d(0, 10, 0.5), new Vec3d(8, 10, 0.5));
        BedPlan plan = BedPlanner.plan(path, halfSettings(3), WorldProbe.ALL_AIR);
        assertFalse(plan.cells().isEmpty());
        assertTrue(plan.cells().stream().noneMatch(BedCell::isHalf), "half layers on flat track");
    }

    /** Track along +x from (0,10) rising 3 over 8: its underside at x, clamped to the path. */
    private static void checkUnderTrack(double top, double x, BedCell c) {
        double cx = Math.max(0, Math.min(8, x));
        double trackY = 10 + 3 * cx / 8;
        assertTrue(top <= trackY + 1e-9, "half of " + c + " top " + top + " > track " + trackY);
    }
}
