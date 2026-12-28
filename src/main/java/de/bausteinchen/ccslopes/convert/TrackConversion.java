package de.bausteinchen.ccslopes.convert;

import java.util.BitSet;
import java.util.function.ObjIntConsumer;

import org.jetbrains.annotations.Nullable;

import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import com.simibubi.create.content.trains.track.TrackMaterial;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/** Converts curves piece by piece to another track material. The track graph only gets to know the new material, once all
 * of a curve has it. */
public final class TrackConversion {
    /** Key inside a saved {@link BezierConnection}. */
    public static final String NBT_KEY = "ccslopes_conversion";

    /** Track types of Steam 'n' Rails, by id because that mod is optional. Universal (phantom) fits standard gauge. */
    private static final ResourceLocation UNIVERSAL = ResourceLocation.fromNamespaceAndPath("railways", "universal");
    private static final ResourceLocation MONORAIL = ResourceLocation.fromNamespaceAndPath("railways", "monorail");

    private TrackConversion() {}

    /** Decides how many of the needed track items are really there, and takes them. */
    @FunctionalInterface
    public interface Payment {
        Payment FREE = needed -> needed;

        /** Takes up to {@code needed} items and returns how many it took. Only called with 1 or more. */
        int take(int needed);
    }

    /**
     * Converts the given segments of the curve from {@code from} to {@code to}, always in whole groups of two. Once
     * every group is converted, the curve simply gets the new material.
     *
     * @param segments segment indices from 0, counted from {@code from}. If the payment does not cover all of them,
     *                 the first ones are converted.
     * @param payment  asked for one item per group that is not converted yet, and only if the conversion is possible
     * @return number of newly converted groups, which is the number of items used. 0 if nothing changed, also when an
     *         end is not loaded, the gauges differ or the curve is being converted to another material.
     */
    public static int convertSegments(ServerLevel level, BlockPos from, BlockPos to, TrackMaterial target,
            int[] segments, Payment payment) {
        BezierConnection curve = curve(level, from, to);
        BezierConnection opposite = curve(level, to, from);
        if (curve == null || opposite == null || !canConvert(curve.getMaterial(), target))
            return 0;

        String targetId = target.id.toString();
        PartialConversion before = PartiallyConverted.of(curve).ccslopes$getConversion();
        if (before == null)
            before = PartialConversion.start(targetId, curve.getTrackItemCost());
        else if (!before.target().equals(targetId))
            return 0;

        int[] pending = before.pendingGroups(segments, curve.getSegmentCount(), curve.isPrimary());
        int added = pending.length == 0 ? 0 : Math.min(pending.length, payment.take(pending.length));
        BitSet groups = new BitSet();
        for (int i = 0; i < added; i++)
            groups.set(pending[i]);
        PartialConversion after = before.with(groups);
        if (added == 0 && !after.isComplete())
            return 0;

        for (BezierConnection end : new BezierConnection[] { curve, opposite }) {
            if (after.isComplete())
                end.setMaterial(target); // also clears the partial state
            else
                PartiallyConverted.of(end).ccslopes$setConversion(after);
        }
        if (after.isComplete())
            TrackEdges.curveReplaced(level, curve);
        ((TrackBlockEntity) level.getBlockEntity(from)).notifyUpdate();
        ((TrackBlockEntity) level.getBlockEntity(to)).notifyUpdate();
        return added;
    }

    /** The curve as seen from {@code from}, or null if it is not there or not loaded. */
    @Nullable
    public static BezierConnection curve(ServerLevel level, BlockPos from, BlockPos to) {
        if (!level.isLoaded(from) || !(level.getBlockEntity(from) instanceof TrackBlockEntity be))
            return null;
        return be.getConnections().get(to);
    }

    /** True if a curve can consist of both materials: two different ones with the same gauge and normal rails. */
    public static boolean canConvert(TrackMaterial from, TrackMaterial to) {
        ResourceLocation gauge = gauge(from);
        return from != to && gauge.equals(gauge(to)) && !gauge.equals(MONORAIL);
    }

    private static ResourceLocation gauge(TrackMaterial material) {
        ResourceLocation type = material.trackType.id;
        return type.equals(UNIVERSAL) ? TrackMaterial.TrackType.STANDARD.id : type;
    }

    /** True if {@link #convertSegments} is in charge of this curve, also while it waits for another material. */
    public static boolean handles(BezierConnection curve, TrackMaterial target) {
        return PartiallyConverted.of(curve).ccslopes$getConversion() != null || canConvert(curve.getMaterial(), target);
    }

    /** The material a curve is being converted to, or null if it has no conversion in progress. */
    @Nullable
    public static TrackMaterial targetOf(@Nullable PartialConversion conversion) {
        if (conversion == null)
            return null;
        ResourceLocation id = ResourceLocation.tryParse(conversion.target());
        return id == null ? null : TrackMaterial.ALL.get(id);
    }

    /** The track items a curve consists of: of its own material, and of the new one if it is partly converted. */
    public static void forEachItem(BezierConnection curve, ObjIntConsumer<TrackMaterial> items) {
        PartialConversion conversion = PartiallyConverted.of(curve).ccslopes$getConversion();
        TrackMaterial target = targetOf(conversion);
        if (target == null) {
            items.accept(curve.getMaterial(), curve.getTrackItemCost());
            return;
        }
        items.accept(curve.getMaterial(), conversion.remainingCount());
        items.accept(target, conversion.convertedCount());
    }

    public static CompoundTag save(PartialConversion conversion) {
        CompoundTag tag = new CompoundTag();
        tag.putString("Target", conversion.target());
        tag.putInt("Groups", conversion.groups());
        tag.putLongArray("Converted", conversion.toBits());
        return tag;
    }

    /** Reads the state from a saved curve; null if there is none, it is broken or its material does not exist. */
    @Nullable
    public static PartialConversion load(CompoundTag curveTag, TrackMaterial curveMaterial) {
        if (!curveTag.contains(NBT_KEY, Tag.TAG_COMPOUND))
            return null;
        CompoundTag tag = curveTag.getCompound(NBT_KEY);
        PartialConversion conversion = PartialConversion
                .load(tag.getString("Target"), tag.getInt("Groups"), tag.getLongArray("Converted")).orElse(null);
        TrackMaterial target = targetOf(conversion);
        return target != null && canConvert(curveMaterial, target) ? conversion : null;
    }
}
