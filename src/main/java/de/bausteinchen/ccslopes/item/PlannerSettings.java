package de.bausteinchen.ccslopes.item;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import de.bausteinchen.ccslopes.geometry.BedSettings;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * Everything the planner menu can set. Stored on the planner item as a data component and sent with the
 * generate request. Empty material slots are {@link Blocks#AIR}.
 * The seed decides where each material goes; the same seed always gives the same bed.
 */
public record PlannerSettings(Geometry geometry, List<Block> materials, List<Integer> weights, Block subgradeMaterial,
                              boolean mixForFull, boolean ghostBlocks, long seed) {

    /** Material slots in the mix. Settings saved with more slots (older versions had 6) are cut to this. */
    public static final int SLOTS = 5;

    /** Geometry part, mirrors {@link BedSettings} but clamps and serialises. */
    public record Geometry(int bedWidth, int bedOffset, boolean parallel, int spacing, int parallelCount,
                           BedSettings.Side side, boolean fillGap, int bedDepth, int clearancePx, boolean subgrade,
                           int subgradeDepth, boolean halfLayers) {

        /** Geometry without half layers. */
        public Geometry(int bedWidth, int bedOffset, boolean parallel, int spacing, int parallelCount,
                        BedSettings.Side side, boolean fillGap, int bedDepth, int clearancePx, boolean subgrade,
                        int subgradeDepth) {
            this(bedWidth, bedOffset, parallel, spacing, parallelCount, side, fillGap, bedDepth, clearancePx, subgrade,
                    subgradeDepth, false);
        }

        static final Codec<BedSettings.Side> SIDE_CODEC = Codec.STRING.xmap(
                s -> { try { return BedSettings.Side.valueOf(s); } catch (Exception e) { return BedSettings.Side.RIGHT; } },
                BedSettings.Side::name);

        public static final Codec<Geometry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.optionalFieldOf("bed_width", 3).forGetter(Geometry::bedWidth),
                Codec.INT.optionalFieldOf("bed_offset", 0).forGetter(Geometry::bedOffset),
                Codec.BOOL.optionalFieldOf("parallel", false).forGetter(Geometry::parallel),
                Codec.INT.optionalFieldOf("spacing", 4).forGetter(Geometry::spacing),
                Codec.INT.optionalFieldOf("parallel_count", 1).forGetter(Geometry::parallelCount),
                SIDE_CODEC.optionalFieldOf("side", BedSettings.Side.RIGHT).forGetter(Geometry::side),
                Codec.BOOL.optionalFieldOf("fill_gap", true).forGetter(Geometry::fillGap),
                Codec.INT.optionalFieldOf("bed_depth", 1).forGetter(Geometry::bedDepth),
                Codec.INT.optionalFieldOf("clearance_px", 0).forGetter(Geometry::clearancePx),
                Codec.BOOL.optionalFieldOf("subgrade", false).forGetter(Geometry::subgrade),
                Codec.INT.optionalFieldOf("subgrade_depth", 8).forGetter(Geometry::subgradeDepth),
                Codec.BOOL.optionalFieldOf("half_layers", false).forGetter(Geometry::halfLayers)
        ).apply(i, Geometry::new));

        public static Geometry defaults() {
            return of(BedSettings.defaults());
        }

        public static Geometry of(BedSettings s) {
            return new Geometry(s.bedWidth(), s.bedOffset(), s.parallel(), s.spacing(), s.parallelCount(), s.side(),
                    s.fillGap(), s.bedDepth(), s.clearancePx(), s.subgrade(), s.subgradeDepth(), s.halfLayers());
        }

        public Geometry clamped(int maxWidth) {
            return new Geometry(Mth.clamp(bedWidth, 1, maxWidth), Mth.clamp(bedOffset, -4, 4), parallel,
                    Mth.clamp(spacing, 3, 16), Mth.clamp(parallelCount, 1, 3), side == null ? BedSettings.Side.RIGHT : side,
                    fillGap, Mth.clamp(bedDepth, 0, 8), Mth.clamp(clearancePx, 0, 4), subgrade, Mth.clamp(subgradeDepth, 1, 32),
                    halfLayers);
        }

        public BedSettings toBed(boolean subgradeActive) {
            return new BedSettings(bedWidth, bedOffset, parallel, spacing, parallelCount, side, fillGap, bedDepth,
                    clearancePx, subgradeActive, subgradeDepth, halfLayers);
        }
    }

    public static final Codec<PlannerSettings> CODEC = RecordCodecBuilder.create(i -> i.group(
            Geometry.CODEC.optionalFieldOf("geometry", Geometry.defaults()).forGetter(PlannerSettings::geometry),
            BuiltInRegistries.BLOCK.byNameCodec().listOf().optionalFieldOf("materials", emptyMaterials()).forGetter(PlannerSettings::materials),
            Codec.INT.listOf().optionalFieldOf("weights", emptyWeights()).forGetter(PlannerSettings::weights),
            BuiltInRegistries.BLOCK.byNameCodec().optionalFieldOf("subgrade_material", Blocks.AIR).forGetter(PlannerSettings::subgradeMaterial),
            Codec.BOOL.optionalFieldOf("mix_for_full", true).forGetter(PlannerSettings::mixForFull),
            Codec.BOOL.optionalFieldOf("ghost_blocks", true).forGetter(PlannerSettings::ghostBlocks),
            Codec.LONG.optionalFieldOf("seed", 0L).forGetter(PlannerSettings::seed)
    ).apply(i, PlannerSettings::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, PlannerSettings> STREAM_CODEC =
            ByteBufCodecs.fromCodecWithRegistries(CODEC);

    public PlannerSettings {
        materials = normalise(materials, Blocks.AIR);
        weights = normalise(weights, 0);
        if (subgradeMaterial == null)
            subgradeMaterial = Blocks.AIR;
    }

    private static <T> List<T> normalise(List<T> in, T fill) {
        List<T> out = new ArrayList<>(SLOTS);
        for (int i = 0; i < SLOTS; i++)
            out.add(in != null && i < in.size() && in.get(i) != null ? in.get(i) : fill);
        return Collections.unmodifiableList(out);
    }

    private static List<Block> emptyMaterials() { return Collections.nCopies(SLOTS, Blocks.AIR); }
    private static List<Integer> emptyWeights() { return Collections.nCopies(SLOTS, 0); }

    public static PlannerSettings defaults() {
        return new PlannerSettings(Geometry.defaults(), emptyMaterials(), emptyWeights(), Blocks.AIR, true, true, 0L);
    }

    public boolean hasMaterial(int slot) {
        return materials.get(slot) != Blocks.AIR;
    }

    /** Weights with empty slots forced to 0. */
    public int[] activeWeights() {
        int[] out = new int[SLOTS];
        for (int i = 0; i < SLOTS; i++)
            out[i] = hasMaterial(i) ? Math.max(0, weights.get(i)) : 0;
        return out;
    }

    public boolean subgradeActive() {
        return geometry.subgrade() && subgradeMaterial != Blocks.AIR;
    }

    public PlannerSettings withGeometry(Geometry g) {
        return new PlannerSettings(g, materials, weights, subgradeMaterial, mixForFull, ghostBlocks, seed);
    }

    public PlannerSettings withMaterials(List<Block> m, List<Integer> w) {
        return new PlannerSettings(geometry, m, w, subgradeMaterial, mixForFull, ghostBlocks, seed);
    }

    public PlannerSettings withSubgradeMaterial(Block b) {
        return new PlannerSettings(geometry, materials, weights, b, mixForFull, ghostBlocks, seed);
    }

    public PlannerSettings withMixForFull(boolean v) {
        return new PlannerSettings(geometry, materials, weights, subgradeMaterial, v, ghostBlocks, seed);
    }

    public PlannerSettings withGhostBlocks(boolean v) {
        return new PlannerSettings(geometry, materials, weights, subgradeMaterial, mixForFull, v, seed);
    }

    public PlannerSettings withSeed(long v) {
        return new PlannerSettings(geometry, materials, weights, subgradeMaterial, mixForFull, ghostBlocks, v);
    }

    public PlannerSettings clamped(int maxWidth) {
        List<Integer> w = new ArrayList<>(SLOTS);
        for (int i = 0; i < SLOTS; i++) w.add(Mth.clamp(weights.get(i), 0, 100));
        return new PlannerSettings(geometry.clamped(maxWidth), materials, w, subgradeMaterial, mixForFull, ghostBlocks, seed);
    }
}
