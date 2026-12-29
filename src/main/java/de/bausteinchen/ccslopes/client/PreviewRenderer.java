package de.bausteinchen.ccslopes.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.simibubi.create.AllBlocks;

import de.bausteinchen.ccslopes.geometry.BedCell;
import de.bausteinchen.ccslopes.geometry.TrackPath;
import de.bausteinchen.ccslopes.geometry.Vec3d;
import de.bausteinchen.ccslopes.schematic.BedBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.lwjgl.opengl.GL11;

/**
 * The rotatable 3D preview inside the planner menu. Blocks are drawn with their material model, copycat layers
 * are the material model squashed to the layer height, which is exactly how a copycat layer looks.
 */
public class PreviewRenderer {
    private static final int MAX_BLOCKS = 12000;
    private static final int MAX_CONTEXT = 6000;

    public float yaw = 45, pitch = 30, zoom = 1, panX, panY;
    public boolean showTrack = true;
    public boolean showContext = false;

    public void reset() {
        yaw = 45;
        pitch = 30;
        zoom = 1;
        panX = 0;
        panY = 0;
    }

    public void render(GuiGraphics g, int x0, int y0, int x1, int y1, BedBuilder.Result result, TrackPath path,
                       double[] trackCentres) {
        if (result == null || result.blocks().isEmpty())
            return;
        int[] b = result.plan().bounds();
        double cx = (b[0] + b[3] + 1) / 2d, cy = (b[1] + b[4] + 1) / 2d, cz = (b[2] + b[5] + 1) / 2d;
        double radius = Math.max(2, Math.sqrt(sq(b[3] - b[0] + 1) + sq(b[4] - b[1] + 3) + sq(b[5] - b[2] + 1)) / 2);
        float scale = (float) (Math.min(x1 - x0, y1 - y0) / (radius * 2.1) * zoom);
        float depth = (float) (radius * scale) + 20;

        Minecraft mc = Minecraft.getInstance();
        BlockRenderDispatcher dispatcher = mc.getBlockRenderer();
        PoseStack ps = g.pose();
        g.enableScissor(x0, y0, x1, y1);
        ps.pushPose();
        ps.translate((x0 + x1) / 2f + panX, (y0 + y1) / 2f + panY, depth + 50);
        ps.scale(scale, -scale, scale);
        ps.mulPose(Axis.XP.rotationDegrees(pitch));
        ps.mulPose(Axis.YP.rotationDegrees(yaw));
        ps.translate(-cx, -cy, -cz);

        Lighting.setupFor3DItems();
        MultiBufferSource.BufferSource buffers = g.bufferSource();
        BlockState empty = AllBlocks.COPYCAT_BASE.getDefaultState();
        int n = 0;
        for (BedBuilder.Placed p : result.blocks()) {
            if (n++ > MAX_BLOCKS) break;
            BlockPos pos = p.pos();
            for (AABB part : GhostRenderer.parts(p)) {
                BlockState material = part.minX - pos.getX() + part.minZ - pos.getZ() > 0.25 ? p.material2() : p.material();
                BlockState show = material != null ? material : empty;
                ps.pushPose();
                ps.translate(part.minX, part.minY, part.minZ);
                ps.scale((float) part.getXsize(), (float) part.getYsize(), (float) part.getZsize());
                dispatcher.renderSingleBlock(show, ps, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
                ps.popPose();
            }
        }

        if (showContext && mc.level != null) {
            int m = 0;
            BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
            outer:
            for (int x = b[0] - 2; x <= b[3] + 2; x++)
                for (int z = b[2] - 2; z <= b[5] + 2; z++)
                    for (int y = b[1] - 2; y <= b[4] + 2; y++) {
                        BlockState s = mc.level.getBlockState(mp.set(x, y, z));
                        if (s.isAir() || s.getRenderShape() != net.minecraft.world.level.block.RenderShape.MODEL)
                            continue;
                        if (++m > MAX_CONTEXT) break outer;
                        ps.pushPose();
                        ps.translate(x + 0.15, y + 0.15, z + 0.15);
                        ps.scale(0.7f, 0.7f, 0.7f);
                        dispatcher.renderSingleBlock(s, ps, buffers, LightTexture.pack(6, 6), OverlayTexture.NO_OVERLAY);
                        ps.popPose();
                    }
        }
        buffers.endBatch();

        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        for (BedBuilder.Placed p : result.blocks()) {
            BedCell c = p.cell();
            if (!c.blocked() && !(c.role() == BedCell.Role.SUBGRADE && !c.grounded()))
                continue;
            float[] col = GhostRenderer.colour(p);
            for (AABB part : GhostRenderer.parts(p))
                LevelRenderer.renderLineBox(ps, lines, part.inflate(0.01), col[0], col[1], col[2], 1);
        }
        for (BedCell c : result.plan().obstacles())
            LevelRenderer.renderLineBox(ps, lines, new AABB(c.x(), c.y(), c.z(), c.x() + 1, c.y() + 1, c.z() + 1).inflate(0.01),
                    GhostRenderer.OBSTACLE[0], GhostRenderer.OBSTACLE[1], GhostRenderer.OBSTACLE[2], 1);
        if (showTrack && path != null)
            drawTrack(ps, lines, path, trackCentres);
        buffers.endBatch(RenderType.lines());

        ps.popPose();
        g.disableScissor();
        // The blocks were drawn far in front of the GUI; without this they would hide buttons drawn on the preview.
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        Lighting.setupFor3DItems();
    }

    private static void drawTrack(PoseStack ps, VertexConsumer lines, TrackPath path, double[] centres) {
        int segments = Mth.clamp((int) Math.ceil(path.length() * 2), 8, 512);
        PoseStack.Pose pose = ps.last();
        for (double c : centres) {
            for (double rail : new double[] {-0.72, 0.72}) {
                Vec3d prev = null;
                for (int i = 0; i <= segments; i++) {
                    double t = i / (double) segments;
                    Vec3d p = path.position(t).add(path.right(t).scale(c + rail)).add(path.normal(t).scale(0.2));
                    if (prev != null) {
                        Vec3d d = p.sub(prev).normalize();
                        boolean main = c == 0;
                        int r = main ? 255 : 200, gr = main ? 210 : 200, bl = main ? 80 : 200;
                        lines.addVertex(pose, (float) prev.x(), (float) prev.y(), (float) prev.z())
                                .setColor(r, gr, bl, 255).setNormal(pose, (float) d.x(), (float) d.y(), (float) d.z());
                        lines.addVertex(pose, (float) p.x(), (float) p.y(), (float) p.z())
                                .setColor(r, gr, bl, 255).setNormal(pose, (float) d.x(), (float) d.y(), (float) d.z());
                    }
                    prev = p;
                }
            }
        }
    }

    private static double sq(double v) {
        return v * v;
    }
}
