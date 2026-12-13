package de.bausteinchen.ccslopes.geometry;

/**
 * Deterministic, exact distribution of materials over an ordered list of cells.
 * <p>
 * Counts are always fixed exactly first (largest remainder method, ties to the lower slot). {@link #scatter}
 * then shuffles their positions with a seed, so materials are mixed randomly over the whole bed while the counts
 * stay exact and preview and export (same seed) stay identical. {@link #distribute} spreads them evenly instead.
 */
public final class MaterialDistributor {
    private MaterialDistributor() {}

    /**
     * @param weights per slot weight, slots with weight &lt;= 0 are ignored
     * @param n       number of cells
     * @return per cell the slot index, or -1 for all cells if no slot is active
     */
    public static int[] distribute(int[] weights, int n) {
        int[] out = new int[n];
        int[] quota = quotas(weights, n);
        if (quota == null) {
            java.util.Arrays.fill(out, -1);
            return out;
        }
        int[] given = new int[weights.length];
        for (int j = 0; j < n; j++) {
            int best = -1;
            double bestLag = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < weights.length; i++) {
                if (given[i] >= quota[i])
                    continue;
                double lag = quota[i] * (j + 1) / (double) n - given[i];
                if (lag > bestLag + 1e-12) {
                    bestLag = lag;
                    best = i;
                }
            }
            out[j] = best;
            given[best]++;
        }
        return out;
    }

    /**
     * Exact counts like {@link #distribute}, but the positions are shuffled with the given seed.
     *
     * @return per cell the slot index, or -1 for all cells if no slot is active
     */
    public static int[] scatter(int[] weights, int n, long seed) {
        int[] out = new int[n];
        int[] quota = quotas(weights, n);
        if (quota == null) {
            java.util.Arrays.fill(out, -1);
            return out;
        }
        int k = 0;
        for (int i = 0; i < quota.length; i++)
            for (int j = 0; j < quota[i]; j++)
                out[k++] = i;
        java.util.Random random = new java.util.Random(seed);
        for (int i = n - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int tmp = out[i];
            out[i] = out[j];
            out[j] = tmp;
        }
        return out;
    }

    /** Exact number of cells per slot, or null if no slot is active. */
    public static int[] quotas(int[] weights, int n) {
        long sum = 0;
        for (int w : weights) if (w > 0) sum += w;
        if (sum == 0)
            return null;
        int[] quota = new int[weights.length];
        double[] rest = new double[weights.length];
        int assigned = 0;
        for (int i = 0; i < weights.length; i++) {
            if (weights[i] <= 0) {
                rest[i] = -1;
                continue;
            }
            double exact = n * (double) weights[i] / sum;
            quota[i] = (int) Math.floor(exact);
            rest[i] = exact - quota[i];
            assigned += quota[i];
        }
        for (int left = n - assigned; left > 0; left--) {
            int best = -1;
            for (int i = 0; i < weights.length; i++)
                if (rest[i] >= 0 && (best < 0 || rest[i] > rest[best] + 1e-12))
                    best = i;
            quota[best]++;
            rest[best] = -0.5; // each slot gets at most one extra
        }
        return quota;
    }

    /**
     * Share for a slot that just got a material: whatever is left up to 100 % after the other set slots, never
     * below 0. The other slots keep their values.
     */
    public static int remainderWeight(int[] weights, boolean[] present, int slot) {
        int used = 0;
        for (int i = 0; i < weights.length; i++)
            if (i != slot && present[i]) used += Math.max(0, weights[i]);
        return Math.max(0, Math.min(100, 100 - used));
    }

    /** Even split in whole percent over the given set slots; remainder to the left-most slots. */
    public static int[] evenWeights(boolean[] present) {
        int count = 0;
        for (boolean p : present) if (p) count++;
        int[] out = new int[present.length];
        if (count == 0)
            return out;
        int base = 100 / count, extra = 100 - base * count;
        for (int i = 0; i < present.length; i++) {
            if (!present[i]) continue;
            out[i] = base + (extra-- > 0 ? 1 : 0);
        }
        return out;
    }
}
