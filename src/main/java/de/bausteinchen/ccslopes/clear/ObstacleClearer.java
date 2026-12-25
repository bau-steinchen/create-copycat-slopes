package de.bausteinchen.ccslopes.clear;

import java.util.List;

import com.simibubi.create.content.trains.track.FakeTrackBlock;
import com.simibubi.create.content.trains.track.ITrackBlock;

import de.bausteinchen.ccslopes.CCSConfig;
import de.bausteinchen.ccslopes.geometry.BedCell;
import de.bausteinchen.ccslopes.geometry.BedPlan;
import de.bausteinchen.ccslopes.geometry.BedPlanner;
import de.bausteinchen.ccslopes.item.PlannerSettings;
import de.bausteinchen.ccslopes.track.TrackPaths;
import de.bausteinchen.ccslopes.track.TrackTarget;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.CommonHooks;

/**
 * Removes the real blocks in the way of the planned bed (for example dirt a roller paved there before): those
 * inside bed cells, which the Schematicannon skips in its "don't replace solid" modes, and those between the bed
 * and the rails. The schematic itself never contains air, so nothing else would ever remove the latter.
 * <p>
 * Only plain blocks are removed: no tracks, no blocks with block entities, nothing unbreakable, and nothing a
 * protection mod refuses (the normal block break event is fired for every block). In survival the drops go to
 * the player.
 */
public final class ObstacleClearer {
    private ObstacleClearer() {}

    public static void clear(ServerPlayer player, TrackTarget target, PlannerSettings rawSettings) {
        int reach = CCSConfig.maxReach();
        if (player.blockPosition().distSqr(target.pos()) > (double) reach * reach) {
            fail(player, Component.translatable("create_copycat_slopes.message.too_far", reach));
            return;
        }
        if (!player.mayBuild()) {
            fail(player, Component.translatable("create_copycat_slopes.message.clear_denied"));
            return;
        }
        ServerLevel level = player.serverLevel();
        PlannerSettings settings = rawSettings.clamped(CCSConfig.maxBedWidth());
        BedPlan plan = TrackPaths.resolve(level, target)
                .map(path -> BedPlanner.plan(path, settings.geometry().toBed(settings.subgradeActive()), TrackPaths.probe(level)))
                .orElse(null);
        if (plan == null) {
            fail(player, Component.translatable("create_copycat_slopes.message.no_track"));
            return;
        }

        List<BedCell> obstacles = plan.toClear();
        int removed = 0, skipped = 0;
        for (BedCell c : obstacles) {
            BlockPos pos = new BlockPos(c.x(), c.y(), c.z());
            if (remove(level, player, pos))
                removed++;
            else
                skipped++;
        }

        if (removed == 0 && skipped == 0) {
            player.displayClientMessage(Component.translatable("create_copycat_slopes.message.clear_nothing"), true);
            return;
        }
        Component msg = skipped == 0
                ? Component.translatable("create_copycat_slopes.message.cleared_obstacles", removed).withStyle(ChatFormatting.GREEN)
                : Component.translatable("create_copycat_slopes.message.cleared_obstacles_skipped", removed, skipped)
                        .withStyle(ChatFormatting.GOLD);
        player.displayClientMessage(msg, false);
    }

    /** Removes one block if it is a plain, breakable block the player may break here. */
    private static boolean remove(ServerLevel level, ServerPlayer player, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!removable(level, pos, state))
            return false;
        if (!level.mayInteract(player, pos))
            return false;
        if (CommonHooks.fireBlockBreak(level, player.gameMode.getGameModeForPlayer(), player, pos, state).isCanceled())
            return false;

        if (!player.isCreative()) {
            for (ItemStack drop : Block.getDrops(state, level, pos, null, player, ItemStack.EMPTY))
                if (!player.getInventory().add(drop))
                    player.drop(drop, false);
        }
        level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(state));
        return level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    static boolean removable(Level level, BlockPos pos, BlockState state) {
        if (state.isAir() || state.canBeReplaced())
            return false;
        if (state.getBlock() instanceof ITrackBlock || state.getBlock() instanceof FakeTrackBlock)
            return false;
        if (state.hasBlockEntity())
            return false;
        return state.getDestroySpeed(level, pos) >= 0;
    }

    private static void fail(ServerPlayer player, Component message) {
        player.displayClientMessage(message.copy().withStyle(ChatFormatting.RED), false);
    }
}
