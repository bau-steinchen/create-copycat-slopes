package de.bausteinchen.ccslopes.convert;

import static org.junit.jupiter.api.Assertions.*;

import java.util.BitSet;

import org.junit.jupiter.api.Test;

class PartialConversionTest {
    private static final String TARGET = "create:andesite";

    private static BitSet bits(int... set) {
        BitSet out = new BitSet();
        for (int i : set) out.set(i);
        return out;
    }

    @Test
    void groupCountMatchesCreatesItemCost() {
        assertEquals(1, PartialConversion.groupCount(1));
        assertEquals(1, PartialConversion.groupCount(2));
        assertEquals(17, PartialConversion.groupCount(33));
        assertEquals(17, PartialConversion.groupCount(34));
    }

    @Test
    void everySegmentHasOneGroupFromBothEnds() {
        for (int segments = 1; segments <= 40; segments++) {
            BitSet seen = new BitSet();
            for (int s = 0; s < segments; s++) {
                int group = PartialConversion.groupOfSegment(s, segments, true);
                seen.set(group);
                int mirrored = PartialConversion.mirrorSegment(s, segments);
                assertEquals(s, PartialConversion.mirrorSegment(mirrored, segments));
                assertEquals(group, PartialConversion.groupOfSegment(mirrored, segments, false), s + " of " + segments);
            }
            assertEquals(PartialConversion.groupCount(segments), seen.cardinality(), "groups of " + segments);
        }
    }

    private static int[] pending(int segments, boolean fromPrimary, int... touched) {
        return PartialConversion.start(TARGET, PartialConversion.groupCount(segments))
                .pendingGroups(touched, segments, fromPrimary);
    }

    @Test
    void oddCountPutsTheSingleSegmentAtTheFarEnd() {
        // 5 segments seen from the primary end: 0 1 | 2 3 | 4
        assertArrayEquals(new int[] { 2 }, pending(5, true, 4));
        assertArrayEquals(new int[] { 2 }, pending(5, false, 0));
        assertArrayEquals(new int[] { 1 }, pending(5, false, 1, 2));
        // 4 segments: 0 1 | 2 3
        assertArrayEquals(new int[] { 1 }, pending(4, false, 0, 1));
    }

    @Test
    void segmentsOutsideTheCurveAreIgnored() {
        assertArrayEquals(new int[] { 2 }, pending(5, true, 4, 5, 99, -1));
        assertArrayEquals(new int[] { 0 }, pending(5, false, 4, 5, 99, -1));
    }

    @Test
    void pendingGroupsKeepTheTravelOrder() {
        assertArrayEquals(new int[] { 1, 2, 3 }, pending(8, true, 3, 4, 5, 6));
        assertArrayEquals(new int[] { 3, 2, 1 }, pending(8, true, 6, 5, 4, 3));
        assertArrayEquals(new int[] { 3, 2, 1 }, pending(8, false, 0, 1, 2, 3, 4, 5));
        PartialConversion started = PartialConversion.start(TARGET, 4).with(bits(2));
        assertArrayEquals(new int[] { 1, 3 }, started.pendingGroups(new int[] { 2, 3, 4, 5, 6 }, 8, true));
    }

    @Test
    void countsAndCompletion() {
        PartialConversion start = PartialConversion.start(TARGET, 3);
        PartialConversion one = start.with(bits(1));
        assertEquals(0, start.convertedCount(), "with() must not change the original");
        assertEquals(1, one.convertedCount());
        assertEquals(2, one.remainingCount());
        assertTrue(one.isConverted(1));
        assertFalse(one.isConverted(0));
        assertEquals(one, one.with(bits(1)), "converting twice changes nothing");
        assertFalse(one.with(bits(0)).isComplete());
        assertTrue(one.with(bits(0, 2)).isComplete());
        assertThrows(IllegalArgumentException.class, () -> start.with(bits(3)));
    }

    @Test
    void savedBitsRoundTrip() {
        PartialConversion state = PartialConversion.start(TARGET, 80).with(bits(0, 63, 64, 79));
        assertEquals(state, PartialConversion.load(state.target(), state.groups(), state.toBits()).orElseThrow());
    }

    @Test
    void brokenDataIsRejected() {
        assertTrue(PartialConversion.load("", 3, new long[] { 1 }).isEmpty());
        assertTrue(PartialConversion.load(TARGET, 0, new long[] { 1 }).isEmpty());
        assertTrue(PartialConversion.load(TARGET, -4, new long[] { 1 }).isEmpty());
        assertTrue(PartialConversion.load(TARGET, 3, new long[0]).isEmpty());
        assertTrue(PartialConversion.load(TARGET, 3, new long[] { 0b1000 }).isEmpty());
    }

    @Test
    void smallLengthChangesKeepTheConvertedStretch() {
        PartialConversion half = PartialConversion.start(TARGET, 10).with(bits(0, 1, 2, 3, 4));
        assertSame(half, half.fitTo(10).orElseThrow());
        for (int groups : new int[] { 8, 9, 11, 12 }) {
            PartialConversion fitted = half.fitTo(groups).orElseThrow();
            assertEquals(groups, fitted.groups());
            assertEquals(groups / 2.0, fitted.convertedCount(), 0.5, "converted of " + groups);
            assertTrue(fitted.isConverted(0));
            assertFalse(fitted.isConverted(groups - 1));
        }
        assertTrue(half.fitTo(7).isEmpty());
        assertTrue(half.fitTo(13).isEmpty());
    }
}
