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

/**
 * Turns a {@link BedPlan} into concrete block states with copycat NBT. Used by preview and export alike, so
 * both show exactly the same blocks.
 */
public final class BedBuilder {
    public static final ResourceLocation COPYCAT_LAYER = ResourceLocation.fromNamespaceAndPath("copycats", "copycat_layer");
    public static final ResourceLocation COPYCAT_BLOCK = ResourceLocation.fromNamespaceAndPath("copycats", "copycat_block");

    /**
     * @param material the material shown/used (null for an empty copycat)
     * @param nbt      block entity data for copycats, null for plain blocks
     */
    public record Placed(BlockPos pos, BlockState state, @Nullable BlockState material, @Nullable CompoundTag nbt,
                         BedCell cell) {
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

        List<BedCell> cells = plan.cells();
        List<Integer> mixIndices = new ArrayList<>();
        for (int i = 0; i < cells.size(); i++) {
            BedCell c = cells.get(i);
            if (c.role() == BedCell.Role.TOP || (c.role() == BedCell.Role.BED && settings.mixForFull()))
                mixIndices.add(i);
        }
        int[] slotOf = new int[cells.size()];
        java.util.Arrays.fill(slotOf, firstSlot);
        int[] assigned = MaterialDistributor.scatter(weights, mixIndices.size(), settings.seed());
        for (int j = 0; j < mixIndices.size(); j++)
            slotOf[mixIndices.get(j)] = assigned[j];

        BlockState subgrade = settings.subgradeActive() ? materialState(level, settings.subgradeMaterial()) : null;
        Block layerBlock = BuiltInRegistries.BLOCK.get(COPYCAT_LAYER);
        Block copycatBlock = BuiltInRegistries.BLOCK.get(COPYCAT_BLOCK);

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
                if (slot >= 0) counts[slot]++;
                mustCopycat = material == null || wouldFall(level, planned, pos, material);
            }

            if (!c.isFull()) {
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
