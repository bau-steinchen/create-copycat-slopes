package de.bausteinchen.ccslopes.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import de.bausteinchen.ccslopes.CopycatSlopes;
import de.bausteinchen.ccslopes.geometry.BedCell;
import de.bausteinchen.ccslopes.item.TrackBedPlannerItem;
import de.bausteinchen.ccslopes.schematic.BedBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Draws the planned bed as outlines in the world while the planner is held. */
@EventBusSubscriber(modid = CopycatSlopes.MOD_ID, value = Dist.CLIENT)
public final class GhostRenderer {
    private static final int MAX_BOXES = 6000;
    /** Purple: a block between bed and rails that the planner can remove. */
    public static final float[] OBSTACLE = {0.85f, 0.3f, 1f, 1f};

    private GhostRenderer() {}

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS)
            return;
        Minecraft mc = Minecraft.getInstance();
        BedBuilder.Result preview = ClientPlannerState.preview;
        if (preview == null || mc.player == null || !ClientPlannerState.showGhosts)
            return;
        if (TrackBedPlannerItem.handHolding(mc.player) == null && !(mc.screen instanceof PlannerScreen))
            return;

        PoseStack ps = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        int n = 0;
        for (BedBuilder.Placed p : preview.blocks()) {
            if (n++ > MAX_BOXES) break;
            if (p.pos().distToCenterSqr(cam) > 96 * 96) continue;
            float[] c = colour(p);
            for (AABB box : parts(p))
                LevelRenderer.renderLineBox(ps, lines, box.deflate(0.002), c[0], c[1], c[2], c[3]);
        }
        for (BedCell c : preview.plan().obstacles()) {
            if (n++ > MAX_BOXES) break;
            if (new BlockPos(c.x(), c.y(), c.z()).distToCenterSqr(cam) > 96 * 96) continue;
            LevelRenderer.renderLineBox(ps, lines, new AABB(c.x(), c.y(), c.z(), c.x() + 1, c.y() + 1, c.z() + 1).inflate(0.004),
                    OBSTACLE[0], OBSTACLE[1], OBSTACLE[2], OBSTACLE[3]);
        }
        buffers.endBatch(RenderType.lines());
        ps.popPose();
    }

    /**
     * World boxes a placed cell fills: one for a full block or layer, one per existing half for a half layer
     * (negative half first).
     */
    public static java.util.List<AABB> parts(BedBuilder.Placed p) {
        BedCell c = p.cell();
        double x = p.pos().getX(), y = p.pos().getY(), z = p.pos().getZ();
        if (!c.isHalf())
            return java.util.List.of(new AABB(x, y, z, x + 1, y + c.layers() / 8d, z + 1));
        boolean alongX = c.halfAxis() == BedCell.HalfAxis.X;
        java.util.List<AABB> out = new java.util.ArrayList<>(2);
        if (c.negLayers() > 0)
            out.add(new AABB(x, y, z, alongX ? x + 0.5 : x + 1, y + c.negLayers() / 8d, alongX ? z + 1 : z + 0.5));
        if (c.posLayers() > 0)
            out.add(new AABB(alongX ? x + 0.5 : x, y, alongX ? z : z + 0.5, x + 1, y + c.posLayers() / 8d, z + 1));
        return out;
    }

    /** Light blue: bed, grey: subgrade, orange: subgrade not reaching ground, red: cell already occupied. */
    public static float[] colour(BedBuilder.Placed p) {
        BedCell c = p.cell();
        if (c.blocked()) return new float[] {1f, 0.2f, 0.2f, 1f};
        if (c.role() == BedCell.Role.SUBGRADE)
            return c.grounded() ? new float[] {0.7f, 0.7f, 0.7f, 0.8f} : new float[] {1f, 0.6f, 0.1f, 1f};
        return new float[] {0.45f, 0.8f, 1f, 0.9f};
    }
}
