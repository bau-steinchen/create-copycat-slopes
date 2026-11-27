package de.bausteinchen.ccslopes.client;

import java.util.List;

import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockOutline;

import de.bausteinchen.ccslopes.CopycatSlopes;
import de.bausteinchen.ccslopes.item.TrackBedPlannerItem;
import de.bausteinchen.ccslopes.network.CCSNetwork;
import de.bausteinchen.ccslopes.track.TrackPaths;
import de.bausteinchen.ccslopes.track.TrackTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Right click with the planner. The client decides which track is meant, because only the client knows which
 * point of a curve the player is looking at (Create's {@link TrackBlockOutline#result}).
 */
@EventBusSubscriber(modid = CopycatSlopes.MOD_ID, value = Dist.CLIENT)
public final class ClientInput {
    private ClientInput() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem())
            return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || TrackBedPlannerItem.handHolding(mc.player) == null)
            return;
        event.setCanceled(true);
        event.setSwingHand(false);

        boolean sneaking = mc.player.isShiftKeyDown();

        // 1. A point on a curve
        TrackBlockOutline.BezierPointSelection curve = TrackBlockOutline.result;
        if (curve != null) {
            open(TrackTarget.bezier(curve.blockEntity().getBlockPos(), curve.loc().curveTarget()));
            return;
        }

        // 2. A track block
        HitResult hit = mc.hitResult;
        if (hit instanceof BlockHitResult bhr && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = bhr.getBlockPos();
            BlockState state = mc.level.getBlockState(pos);
            if (state.getBlock() instanceof TrackBlock) {
                List<BlockPos> connections = TrackPaths.connections(mc.level, pos);
                if (!connections.isEmpty()) {
                    int index = 0;
                    TrackTarget current = ClientPlannerState.selected;
                    if (current != null && current.kind() == TrackTarget.Kind.BEZIER && current.pos().equals(pos))
                        index = Math.max(0, connections.indexOf(current.other()));
                    if (sneaking && connections.size() > 1) {
                        index = (index + 1) % connections.size();
                        ClientPlannerState.selected = TrackTarget.bezier(pos, connections.get(index));
                        ClientPlannerState.preview = null;
                        mc.player.displayClientMessage(Component.translatable(
                                "create_copycat_slopes.message.connection", index + 1, connections.size()), true);
                        return;
                    }
                    open(TrackTarget.bezier(pos, connections.get(index)));
                    return;
                }
                if (TrackPaths.isRamp(state)) {
                    open(TrackTarget.ramp(pos));
                    return;
                }
            }
        }

        // 3. Anything else
        if (sneaking) {
            ClientPlannerState.clear();
            mc.player.displayClientMessage(Component.translatable("create_copycat_slopes.message.cleared"), true);
        } else {
            mc.player.displayClientMessage(Component.translatable("create_copycat_slopes.message.no_track"), true);
        }
    }

    private static void open(TrackTarget target) {
        ClientPlannerState.selected = target;
        PacketDistributor.sendToServer(new CCSNetwork.OpenPlanner(target));
    }
}
