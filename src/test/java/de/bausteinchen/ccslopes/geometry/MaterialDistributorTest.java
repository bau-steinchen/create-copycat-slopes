package de.bausteinchen.ccslopes.geometry;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class MaterialDistributorTest {

    @Test
    void exactCounts() {
        int[] slots = MaterialDistributor.distribute(new int[] {70, 20, 10, 0, 0, 0}, 200);
        int[] count = new int[6];
        for (int s : slots) count[s]++;
        assertArrayEquals(new int[] {140, 40, 20, 0, 0, 0}, count);
    }

    @Test
    void remainderGoesToLargestFraction() {
        int[] q = MaterialDistributor.quotas(new int[] {34, 33, 33, 0, 0, 0}, 10);
        assertArrayEquals(new int[] {4, 3, 3, 0, 0, 0}, q);
        int[] q2 = MaterialDistributor.quotas(new int[] {1, 1, 1, 0, 0, 0}, 4);
        assertArrayEquals(new int[] {2, 1, 1, 0, 0, 0}, q2);
    }

    @Test
    void evenlySpreadAlongTrack() {
        int[] slots = MaterialDistributor.distribute(new int[] {50, 50, 0, 0, 0, 0}, 100);
        for (int i = 0; i + 1 < slots.length; i += 2)
            assertNotEquals(slots[i], slots[i + 1]);
        int[] s2 = MaterialDistributor.distribute(new int[] {70, 20, 10, 0, 0, 0}, 1000);
        for (int start = 0; start < 1000; start += 100) {
            int gravel = 0;
            for (int i = start; i < start + 100; i++) if (s2[i] == 0) gravel++;
            assertTrue(gravel >= 69 && gravel <= 71, "window " + start + ": " + gravel);
        }
    }

    @Test
    void noMaterialGivesEmpty() {
        for (int s : MaterialDistributor.distribute(new int[6], 10))
            assertEquals(-1, s);
    }

    @Test
    void evenWeights() {
        assertArrayEquals(new int[] {34, 0, 33, 33, 0, 0},
                MaterialDistributor.evenWeights(new boolean[] {true, false, true, true, false, false}));
        assertArrayEquals(new int[] {100, 0, 0, 0, 0, 0},
                MaterialDistributor.evenWeights(new boolean[] {true, false, false, false, false, false}));
    }

    @Test
    void deterministic() {
        assertArrayEquals(MaterialDistributor.distribute(new int[] {13, 27, 60, 0, 0, 0}, 777),
                MaterialDistributor.distribute(new int[] {13, 27, 60, 0, 0, 0}, 777));
    }
}
