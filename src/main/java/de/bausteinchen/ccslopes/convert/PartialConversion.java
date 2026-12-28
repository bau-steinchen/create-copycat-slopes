package de.bausteinchen.ccslopes.convert;

import java.util.Arrays;
import java.util.BitSet;
import java.util.Optional;

/**
 * Which parts of a Create curve already have a second track material. Immutable and free of Minecraft classes.
 *
 * <p>Create draws a curve in segments of about half a block and charges one track item per two segments. That pair is
 * a group here, the smallest unit that can be converted. Groups are always counted from the primary end of the curve,
 * so both ends share the same state. With an odd segment count the pairs would not line up when counted from the
 * other end, so only segment indices are mirrored, see {@link #groupOfSegment}.
 */
public final class PartialConversion {
    /**
     * Largest difference in groups that {@link #fitTo} accepts. Create moves the ends of smoothed slopes after it has
     * measured them, so a reloaded or printed curve can be slightly longer or shorter.
     */
    static final int MAX_GROUP_DRIFT = 2;

    private final String target;
    private final int groups;
    private final BitSet converted;

    private PartialConversion(String target, int groups, BitSet converted) {
        this.target = target;
        this.groups = groups;
        this.converted = converted;
    }

    /** Nothing converted yet. */
    public static PartialConversion start(String target, int groups) {
        if (groups <= 0)
            throw new IllegalArgumentException("groups must be positive: " + groups);
        return new PartialConversion(target, groups, new BitSet(groups));
    }

    /** Restores saved state; empty if the data makes no sense. */
    public static Optional<PartialConversion> load(String target, int groups, long[] bits) {
        BitSet converted = BitSet.valueOf(bits);
        if (target.isBlank() || groups <= 0 || converted.isEmpty() || converted.length() > groups)
            return Optional.empty();
        return Optional.of(new PartialConversion(target, groups, converted));
    }

    /** Number of groups for a segment count, the same as Create's track item cost. */
    public static int groupCount(int segments) {
        return (segments + 1) / 2;
    }

    /** The same segment counted from the other end of the curve. */
    public static int mirrorSegment(int segment, int segments) {
        return segments - 1 - segment;
    }

    /**
     * Group of a segment.
     *
     * @param segment     index from 0, counted from the end the curve is looked at from
     * @param fromPrimary whether that end is the primary one
     */
    public static int groupOfSegment(int segment, int segments, boolean fromPrimary) {
        return (fromPrimary ? segment : mirrorSegment(segment, segments)) / 2;
    }

    /**
     * Groups touched by the given segments that are not converted yet, each once and in the order of the segments.
     * Segments outside the curve are ignored.
     */
    public int[] pendingGroups(int[] segmentsInOrder, int segments, boolean fromPrimary) {
        return Arrays.stream(segmentsInOrder).filter(s -> s >= 0 && s < segments)
                .map(s -> groupOfSegment(s, segments, fromPrimary)).filter(g -> !isConverted(g)).distinct().toArray();
    }

    /** This state plus the given groups. */
    public PartialConversion with(BitSet moreGroups) {
        if (moreGroups.length() > groups)
            throw new IllegalArgumentException("group " + (moreGroups.length() - 1) + " outside of " + groups);
        BitSet union = (BitSet) converted.clone();
        union.or(moreGroups);
        return new PartialConversion(target, groups, union);
    }

    /**
     * The state for a curve that has {@code actualGroups} groups. Small differences are resampled so that no paid
     * tracks get lost, larger ones mean the state belongs to another curve and give an empty result.
     */
    public Optional<PartialConversion> fitTo(int actualGroups) {
        if (actualGroups == groups)
            return Optional.of(this);
        if (actualGroups <= 0 || Math.abs(actualGroups - groups) > MAX_GROUP_DRIFT)
            return Optional.empty();
        BitSet resampled = new BitSet(actualGroups);
        for (int g = 0; g < actualGroups; g++)
            resampled.set(g, converted.get((2 * g + 1) * groups / (2 * actualGroups)));
        return Optional.of(new PartialConversion(target, actualGroups, resampled));
    }

    public String target() {
        return target;
    }

    public int groups() {
        return groups;
    }

    public boolean isConverted(int group) {
        return converted.get(group);
    }

    public int convertedCount() {
        return converted.cardinality();
    }

    public int remainingCount() {
        return groups - convertedCount();
    }

    public boolean isComplete() {
        return remainingCount() == 0;
    }

    /** Converted groups as bits, for saving. */
    public long[] toBits() {
        return converted.toLongArray();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof PartialConversion other && groups == other.groups && target.equals(other.target)
                && converted.equals(other.converted);
    }

    @Override
    public int hashCode() {
        return 31 * (31 * target.hashCode() + groups) + converted.hashCode();
    }

    @Override
    public String toString() {
        return "PartialConversion[" + target + ", " + converted + " of " + groups + "]";
    }
}
