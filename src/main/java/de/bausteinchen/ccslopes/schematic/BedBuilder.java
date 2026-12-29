package de.bausteinchen.ccslopes.schematic;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.decoration.copycat.CopycatBlock;

import de.bausteinchen.ccslopes.geometry.BedCell;
import de.bausteinchen.ccslopes.geometry.BedPlan;
import de.bausteinchen.ccslopes.geometry.BedPlanner;
import de.bausteinchen.ccslopes.geometry.MaterialDistributor;
import de.bausteinchen.ccslopes.geometry.TrackPath;
import de.bausteinchen.ccslopes.item.PlannerSettings;
import de.bausteinchen.ccslopes.track.TrackPaths;
import de.bausteinchen.ccslopes.track.TrackTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Turns a {@link BedPlan} into concrete block states with copycat NBT. Used by preview and export alike, so
 * both show exactly the same blocks.
 */
public final class BedBuilder {
    public static final ResourceLocation COPYCAT_LAYER = ResourceLocation.fromNamespaceAndPath("copycats", "copycat_layer");
    public static final ResourceLocation COPYCAT_BLOCK = ResourceLocation.fromNamespaceAndPath("copycats", "copycat_block");
    public static final ResourceLocation COPYCAT_HALF_LAYER = ResourceLocation.fromNamespaceAndPath("copycats", "copycat_half_layer");
    /** Copycats+ multi-state storage keys of a half layer, named after its block state properties. */
    public static final String NEGATIVE_LAYERS = "negative_layers", POSITIVE_LAYERS = "positive_layers";

    /**
     * @param material  the material shown/used (null for an empty copycat); for a half layer the negative half's
     * @param nbt       block entity data for copycats, null for plain blocks
     * @param material2 for a half layer the positive half's material, otherwise the same as {@code material}
     */
    public record Placed(BlockPos pos, BlockState state, @Nullable BlockState material, @Nullable CompoundTag nbt,
                         BedCell cell, @Nullable BlockState material2) {
        public Placed(BlockPos pos, BlockState state, @Nullable BlockState material, @Nullable CompoundTag nbt, BedCell cell) {
            this(pos, state, material, nbt, cell, material);
        }

        public boolean isCopycat() { return nbt != null; }
    }

    public record Result(BedPlan plan, List<Placed> blocks, int[] materialCounts, int subgradeCount, int copycatLayers,
                         int copycatBlocks) {}

    private BedBuilder() {}

    public static Optional<Result> build(Level level, TrackTarget target, PlannerSettings settings) {
        return TrackPaths.resolve(level, target).map(path -> build(level, path, settings));
    }

    public static Result build(Level level, TrackPath path, PlannerSettings settings) {
        BedPlan plan = BedPlanner.plan(path, settings.geometry().toBed(settings.subgradeActive()), TrackPaths.probe(level));
        HolderLookup.Provider registries = level.registryAccess();

        BlockState[] mix = new BlockState[PlannerSettings.SLOTS];
        for (int i = 0; i < mix.length; i++)
            mix[i] = settings.hasMaterial(i) ? materialState(level, settings.materials().get(i)) : null;
        int[] weights = settings.activeWeights();
        for (int i = 0; i < mix.length; i++)
            if (mix[i] == null) weights[i] = 0;
        int firstSlot = -1;
        for (int i = 0; i < mix.length; i++)
            if (weights[i] > 0) { firstSlot = i; break; }

        // Every mixed cell takes one material; a half layer takes one per half, so each half is its own unit.
        List<BedCell> cells = plan.cells();
        List<int[]> mixUnits = new ArrayList<>();
        for (int i = 0; i < cells.size(); i++) {
            BedCell c = cells.get(i);
            if (c.role() == BedCell.Role.TOP || (c.role() == BedCell.Role.BED && settings.mixForFull())) {
                if (c.isHalf()) {
                    if (c.negLayers() > 0) mixUnits.add(new int[] {i, 0});
                    if (c.posLayers() > 0) mixUnits.add(new int[] {i, 1});
                } else {
                    mixUnits.add(new int[] {i, 0});
                }
            }
        }
        int[] slotOf = new int[cells.size()];
        int[] slotOf2 = new int[cells.size()];
        java.util.Arrays.fill(slotOf, firstSlot);
        java.util.Arrays.fill(slotOf2, -2);
        int[] assigned = MaterialDistributor.scatter(weights, mixUnits.size(), settings.seed());
        for (int j = 0; j < mixUnits.size(); j++) {
            int[] u = mixUnits.get(j);
            if (u[1] == 0) slotOf[u[0]] = assigned[j];
            else slotOf2[u[0]] = assigned[j];
        }

        BlockState subgrade = settings.subgradeActive() ? materialState(level, settings.subgradeMaterial()) : null;
        Block layerBlock = BuiltInRegistries.BLOCK.get(COPYCAT_LAYER);
        Block copycatBlock = BuiltInRegistries.BLOCK.get(COPYCAT_BLOCK);
        Block halfLayerBlock = BuiltInRegistries.BLOCK.get(COPYCAT_HALF_LAYER);

        Set<BlockPos> planned = new HashSet<>();
        for (BedCell c : cells)
            if (c.role() != BedCell.Role.SUBGRADE || subgrade != null)
                planned.add(new BlockPos(c.x(), c.y(), c.z()));

        List<Placed> out = new ArrayList<>(cells.size());
        int[] counts = new int[PlannerSettings.SLOTS];
        int subCount = 0, layers = 0, ccBlocks = 0;
        for (int i = 0; i < cells.size(); i++) {
            BedCell c = cells.get(i);
            BlockPos pos = new BlockPos(c.x(), c.y(), c.z());
            BlockState material;
            boolean mustCopycat;
            if (c.role() == BedCell.Role.SUBGRADE) {
                if (subgrade == null) continue;
                material = subgrade;
                mustCopycat = wouldFall(level, planned, pos, material);
                subCount++;
            } else {
                int slot = slotOf[i];
                material = slot >= 0 ? mix[slot] : null;
                if (slot >= 0 && !c.isHalf()) counts[slot]++;
                mustCopycat = material == null || wouldFall(level, planned, pos, material);
            }

            if (c.isHalf()) {
                int slot2 = slotOf2[i] == -2 ? slotOf[i] : slotOf2[i];
                BlockState material2 = slot2 >= 0 ? mix[slot2] : null;
                if (c.negLayers() > 0 && slotOf[i] >= 0) counts[slotOf[i]]++;
                if (c.posLayers() > 0 && slot2 >= 0) counts[slot2]++;
                if (c.negLayers() == 0) material = null;
                if (c.posLayers() == 0) material2 = null;
                BlockState state = halfLayerState(halfLayerBlock, c);
                out.add(new Placed(pos, state, material, halfLayerNbt(registries, state, c, material, material2), c, material2));
                layers++;
            } else if (!c.isFull()) {
                BlockState state = layerBlock.defaultBlockState();
                if (state.hasProperty(BlockStateProperties.LAYERS))
                    state = state.setValue(BlockStateProperties.LAYERS, c.layers());
                if (state.hasProperty(BlockStateProperties.FACING))
                    state = state.setValue(BlockStateProperties.FACING, Direction.UP);
                out.add(new Placed(pos, state, material, copycatNbt(registries, state, material), c));
                layers++;
            } else if (mustCopycat) {
                BlockState state = copycatBlock.defaultBlockState();
                out.add(new Placed(pos, state, material, copycatNbt(registries, state, material), c));
                ccBlocks++;
            } else {
                out.add(new Placed(pos, material, material, null, c));
            }
        }
        return new Result(plan, out, counts, subCount, layers, ccBlocks);
    }

    /** Copycats+ half layer standing on the floor, split along the cell's axis. */
    private static BlockState halfLayerState(Block block, BedCell c) {
        BlockState state = block.defaultBlockState();
        state = withProperty(state, "axis", c.halfAxis() == BedCell.HalfAxis.Z ? "z" : "x");
        state = withProperty(state, "half", "bottom");
        state = withProperty(state, NEGATIVE_LAYERS, String.valueOf(c.negLayers()));
        return withProperty(state, POSITIVE_LAYERS, String.valueOf(c.posLayers()));
    }

    private static BlockState withProperty(BlockState state, String name, String value) {
        Property<?> property = state.getBlock().getStateDefinition().getProperty(name);
        return property == null ? state : withValue(state, property, value);
    }

    private static <T extends Comparable<T>> BlockState withValue(BlockState state, Property<T> property, String value) {
        return property.getValue(value).map(v -> state.setValue(property, v)).orElse(state);
    }

    /**
     * Copycats+ multi-state block entity data of a half layer: one entry per existing half under
     * {@code material_data}, in the layout Copycats+ writes itself.
     */
    private static CompoundTag halfLayerNbt(HolderLookup.Provider registries, BlockState copycat, BedCell c,
                                            @Nullable BlockState negative, @Nullable BlockState positive) {
        CompoundTag tag = copycatNbt(registries, copycat, null);
        tag.remove("Material");
        tag.remove("Item");
        CompoundTag data = new CompoundTag();
        if (c.negLayers() > 0) data.put(NEGATIVE_LAYERS, materialItem(registries, negative));
        if (c.posLayers() > 0) data.put(POSITIVE_LAYERS, materialItem(registries, positive));
        tag.put("material_data", data);
        return tag;
    }

    private static CompoundTag materialItem(HolderLookup.Provider registries, @Nullable BlockState material) {
        CompoundTag item = new CompoundTag();
        if (material == null) {
            item.put("material", NbtUtils.writeBlockState(AllBlocks.COPYCAT_BASE.getDefaultState()));
            item.put("consumedItem", ItemStack.EMPTY.saveOptional(registries));
        } else {
            item.put("material", NbtUtils.writeBlockState(material));
            item.put("consumedItem", new ItemStack(material.getBlock()).saveOptional(registries));
        }
        item.putBoolean("enableCT", true);
        return item;
    }

    /**
     * Full cells are real blocks. Only gravel, sand etc. with nothing below (neither bed nor world) would drop out
     * of the bed, so that single lowest block becomes a copycat block and carries the real blocks above it.
     */
    private static boolean wouldFall(Level level, Set<BlockPos> planned, BlockPos pos, BlockState material) {
        if (!(material.getBlock() instanceof FallingBlock))
            return false;
        BlockPos below = pos.below();
        return !planned.contains(below) && FallingBlock.isFree(level.getBlockState(below));
    }

    /** The block state a copycat would take for this block, or null if copycats refuse it. */
    @Nullable
    public static BlockState materialState(Level level, Block block) {
        if (block == null || block == Blocks.AIR)
            return null;
        if (AllBlocks.COPYCAT_STEP.get() instanceof CopycatBlock cb)
            return cb.getAcceptedBlockState(level, BlockPos.ZERO, new ItemStack(block), Direction.UP);
        return block.defaultBlockState();
    }

    public static boolean isAcceptedMaterial(Level level, ItemStack stack) {
        if (stack.isEmpty())
            return false;
        return AllBlocks.COPYCAT_STEP.get() instanceof CopycatBlock cb
                && cb.getAcceptedBlockState(level, BlockPos.ZERO, stack, Direction.UP) != null;
    }

    /** Copycat block entity data in the same layout Create/Copycats+ write themselves ("Material", "Item"). */
    @Nullable
    private static CompoundTag copycatNbt(HolderLookup.Provider registries, BlockState copycat, @Nullable BlockState material) {
        CompoundTag tag = new CompoundTag();
        if (copycat.getBlock() instanceof net.minecraft.world.level.block.EntityBlock eb) {
            BlockEntity be = eb.newBlockEntity(BlockPos.ZERO, copycat);
            if (be != null) {
                ResourceLocation id = BlockEntityType.getKey(be.getType());
                if (id != null) tag.putString("id", id.toString());
            }
        }
        if (material == null) {
            tag.put("Material", NbtUtils.writeBlockState(AllBlocks.COPYCAT_BASE.getDefaultState()));
            tag.put("Item", new CompoundTag());
            return tag;
        }
        tag.put("Material", NbtUtils.writeBlockState(material));
        tag.put("Item", new ItemStack(material.getBlock()).save(registries));
        return tag;
    }
}
