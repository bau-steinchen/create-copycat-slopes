package de.bausteinchen.ccslopes.gametest;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.contraptions.actors.roller.RollerMovementBehaviour;
import com.simibubi.create.content.schematics.SchematicItem;
import com.simibubi.create.content.schematics.SchematicProcessor;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import com.simibubi.create.content.trains.track.TrackMaterial;
import com.simibubi.create.content.trains.track.TrackShape;

import net.createmod.catnip.data.Couple;
import de.bausteinchen.ccslopes.CopycatSlopes;
import de.bausteinchen.ccslopes.geometry.BedCell;
import de.bausteinchen.ccslopes.item.PlannerSettings;
import de.bausteinchen.ccslopes.roller.RollerProtection;
import de.bausteinchen.ccslopes.schematic.BedBuilder;
import de.bausteinchen.ccslopes.schematic.SchematicExporter;
import de.bausteinchen.ccslopes.schematic.SchematicWriter;
import de.bausteinchen.ccslopes.track.TrackTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * In-game checks: a real Create curve and a ramp chain, exported, placed back the way Create's printer does it
 * (with {@link SchematicProcessor}), and compared block by block including the copycat materials.
 * Run with {@code gradlew runGameTestServer}.
 */
@GameTestHolder(CopycatSlopes.MOD_ID)
@PrefixGameTestTemplate(false)
public class CCSGameTests {

    private static PlannerSettings settings(Block... mix) {
        List<Block> m = new ArrayList<>();
        List<Integer> w = new ArrayList<>();
        for (Block b : mix) { m.add(b); w.add(100 / mix.length); }
        return PlannerSettings.defaults().withMaterials(m, w);
    }

    /** Builds a curved slope: 4 up over 16 forward, 3 to the side. */
    private static TrackTarget buildCurve(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos a = h.absolutePos(new BlockPos(4, 2, 1));
        BlockPos b = h.absolutePos(new BlockPos(7, 6, 17));
        BlockState track = AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE, TrackShape.ZO)
                .setValue(TrackBlock.HAS_BE, true);
        level.setBlock(a, track, 3);
        level.setBlock(b, track, 3);
        Vec3 axisA = new Vec3(0, 0, 1), axisB = new Vec3(0, 0, -1);
        Vec3 startA = Vec3.atBottomCenterOf(a).add(axisA.scale(0.5));
        Vec3 startB = Vec3.atBottomCenterOf(b).add(axisB.scale(0.5));
        Vec3 up = new Vec3(0, 1, 0);
        BezierConnection bc = new BezierConnection(Couple.create(a, b), Couple.create(startA, startB),
                Couple.create(axisA, axisB), Couple.create(up, up), true, false, TrackMaterial.ANDESITE);
        ((TrackBlockEntity) level.getBlockEntity(a)).addConnection(bc);
        ((TrackBlockEntity) level.getBlockEntity(b)).addConnection(bc.secondary());
        return TrackTarget.bezier(a, b);
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void curveExportRoundTrip(GameTestHelper h) {
        TrackTarget target = buildCurve(h);
        PlannerSettings s = settings(Blocks.ANDESITE, Blocks.GRAVEL, Blocks.STONE_BRICKS);
        BedBuilder.Result result = BedBuilder.build(h.getLevel(), target, s).orElseThrow(() -> new AssertionError("no path"));
        h.assertTrue(!result.blocks().isEmpty(), "empty bed");
        h.assertTrue(result.copycatLayers() > 0, "no copycat layers on a slope");
        roundTrip(h, result);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void emptyCopycatsWithoutMaterial(GameTestHelper h) {
        TrackTarget target = buildCurve(h);
        BedBuilder.Result result = BedBuilder.build(h.getLevel(), target, PlannerSettings.defaults()).orElseThrow();
        for (BedBuilder.Placed p : result.blocks())
            h.assertTrue(p.isCopycat(), "non-copycat without material at " + p.pos());
        roundTrip(h, result);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void rampChain(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockState ramp = AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE, TrackShape.AN);
        BlockPos first = h.absolutePos(new BlockPos(8, 2, 14));
        for (int i = 0; i < 5; i++)
            level.setBlock(first.offset(0, i, -i), ramp, 3);
        BedBuilder.Result result = BedBuilder.build(level, TrackTarget.ramp(first.offset(0, 2, -2)), settings(Blocks.STONE)).orElseThrow();
        h.assertTrue(!result.blocks().isEmpty(), "empty ramp bed");
        for (BedBuilder.Placed p : result.blocks())
            h.assertFalse(level.getBlockState(p.pos()).getBlock() instanceof TrackBlock, "bed inside track at " + p.pos());
        h.succeed();
    }

    /** With the default guard the roller refuses copycats of Create and Copycats+, but still breaks stone. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void rollerSparesCopycats(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        RollerMovementBehaviour roller = new RollerMovementBehaviour();
        BlockPos pos = h.absolutePos(new BlockPos(2, 2, 2));
        BlockState layer = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("copycats", "copycat_layer"))
                .defaultBlockState();
        for (BlockState copycat : List.of(layer, AllBlocks.COPYCAT_STEP.getDefaultState(), AllBlocks.COPYCAT_PANEL.getDefaultState())) {
            level.setBlock(pos, copycat, 3);
            h.assertTrue(RollerProtection.isCopycat(copycat), "not seen as copycat: " + copycat);
            h.assertFalse(roller.canBreak(level, pos, copycat), "roller would break " + copycat);
        }
        level.setBlock(pos, Blocks.STONE.defaultBlockState(), 3);
        h.assertTrue(roller.canBreak(level, pos, Blocks.STONE.defaultBlockState()), "roller no longer breaks stone");
        h.succeed();
    }

    /** A bezier that climbs counts as a slope, a flat curve does not. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void slopeDetection(GameTestHelper h) {
        TrackTarget target = buildCurve(h);
        TrackBlockEntity be = (TrackBlockEntity) h.getLevel().getBlockEntity(target.pos());
        BezierConnection bc = be.getConnections().get(target.other());
        h.assertTrue(RollerProtection.isRise(bc.starts.getFirst().y, bc.starts.getSecond().y), "climbing curve not a slope");
        h.assertFalse(RollerProtection.isRise(64.0, 64.0), "flat curve seen as slope");
        h.assertTrue(RollerProtection.isRise(64.0, 64.0625), "1/16 rise not seen");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void exporterGivesDeployedSchematic(GameTestHelper h) {
        TrackTarget target = buildCurve(h);
        SchematicExporter.Export export;
        try {
            export = SchematicExporter.export(h.getLevel(), "ccs-gametest", target, settings(Blocks.ANDESITE), "ccs_gametest");
        } catch (SchematicExporter.ExportException e) {
            throw new AssertionError("export failed: " + e.getMessage());
        }
        ItemStack item = export.item();
        h.assertTrue(AllItems.SCHEMATIC.isIn(item), "not a schematic item");
        h.assertTrue(Boolean.TRUE.equals(item.get(AllDataComponents.SCHEMATIC_DEPLOYED)), "not deployed");
        int[] b = export.result().plan().bounds();
        h.assertValueEqual(item.get(AllDataComponents.SCHEMATIC_ANCHOR), new BlockPos(b[0], b[1], b[2]), "anchor");
        h.assertValueEqual(item.get(AllDataComponents.SCHEMATIC_BOUNDS), export.written().size(), "bounds");
        // Create itself must be able to read the file back from the upload folder (as the cannon does)
        StructureTemplate loaded = SchematicItem.loadSchematic(h.getLevel(), item);
        h.assertValueEqual(loaded.getSize(), export.written().size(), "size as read by Create");
        h.succeed();
    }

    /** Full cells are real gravel, only the lowest block over air is a copycat, and nothing falls after placing. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void gravelUsesRealBlocksAndStays(GameTestHelper h) {
        TrackTarget target = buildCurve(h);
        PlannerSettings base = settings(Blocks.GRAVEL);
        PlannerSettings.Geometry g = base.geometry();
        PlannerSettings s = base.withGeometry(new PlannerSettings.Geometry(g.bedWidth(), g.bedOffset(), g.parallel(),
                g.spacing(), g.parallelCount(), g.side(), g.fillGap(), 3, g.clearancePx(), g.subgrade(), g.subgradeDepth()));
        BedBuilder.Result result = BedBuilder.build(h.getLevel(), target, s).orElseThrow();
        java.util.Map<BlockPos, BedBuilder.Placed> byPos = new java.util.HashMap<>();
        result.blocks().forEach(p -> byPos.put(p.pos(), p));
        int real = 0, carriers = 0;
        for (BedBuilder.Placed p : result.blocks()) {
            if (!p.cell().isFull()) continue;
            if (p.isCopycat()) {
                carriers++;
                h.assertFalse(byPos.containsKey(p.pos().below()), "copycat block although supported at " + p.pos());
                h.assertTrue(h.getLevel().getBlockState(p.pos().below()).isAir(), "copycat block on ground at " + p.pos());
            } else {
                real++;
                h.assertTrue(p.state().is(Blocks.GRAVEL), "expected gravel at " + p.pos());
            }
        }
        h.assertTrue(real > 0 && carriers > 0, "real " + real + " carriers " + carriers);
        roundTrip(h, result);
        h.runAfterDelay(60, () -> {
            for (BedBuilder.Placed p : result.blocks())
                h.assertValueEqual(h.getLevel().getBlockState(p.pos()), p.state(), "after 60 ticks at " + p.pos());
            h.succeed();
        });
    }

    private static void checkHalf(GameTestHelper h, ServerLevel level, CompoundTag data, String key, int layers,
                                  BlockState expected, BedBuilder.Placed p) {
        if (layers == 0)
            return;
        h.assertTrue(data.contains(key), "half " + key + " missing at " + p.pos() + ": " + data);
        BlockState material = NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), data.getCompound(key).getCompound("material"));
        h.assertValueEqual(material, expected != null ? expected : AllBlocks.COPYCAT_BASE.getDefaultState(),
                "half " + key + " material at " + p.pos());
    }

    /** Half layers on a climbing curve: real Copycats+ half layers with one material per half survive the printer. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void halfLayersRoundTrip(GameTestHelper h) {
        TrackTarget target = buildCurve(h);
        PlannerSettings base = settings(Blocks.ANDESITE, Blocks.GRAVEL, Blocks.STONE_BRICKS);
        PlannerSettings.Geometry g = base.geometry();
        PlannerSettings s = base.withGeometry(new PlannerSettings.Geometry(g.bedWidth(), g.bedOffset(), g.parallel(),
                g.spacing(), g.parallelCount(), g.side(), g.fillGap(), g.bedDepth(), g.clearancePx(), g.subgrade(),
                g.subgradeDepth(), true));
        BedBuilder.Result result = BedBuilder.build(h.getLevel(), target, s).orElseThrow();
        long halves = result.blocks().stream().filter(p -> p.cell().isHalf()).count();
        h.assertTrue(halves > 0, "no half layers on a climbing curve");
        ResourceLocation halfId = ResourceLocation.fromNamespaceAndPath("copycats", "copycat_half_layer");
        for (BedBuilder.Placed p : result.blocks())
            if (p.cell().isHalf())
                h.assertValueEqual(BuiltInRegistries.BLOCK.getKey(p.state().getBlock()), halfId, "block at " + p.pos());
        roundTrip(h, result);
        h.succeed();
    }

    /** Writes, reloads and places the schematic like Create's printer, then compares block by block. */
    private static void roundTrip(GameTestHelper h, BedBuilder.Result result) {
        ServerLevel level = h.getLevel();
        try {
            SchematicWriter.Written w = SchematicWriter.write(result.blocks());
            CompoundTag nbt = NbtIo.readCompressed(new ByteArrayInputStream(w.gzipped()), NbtAccounter.unlimitedHeap());
            StructureTemplate template = new StructureTemplate();
            template.load(level.holderLookup(Registries.BLOCK), nbt);
            h.assertValueEqual(template.getSize(), w.size(), "size");
            StructurePlaceSettings ps = new StructurePlaceSettings();
            ps.addProcessor(SchematicProcessor.INSTANCE);
            template.placeInWorld(level, w.origin(), w.origin(), ps, level.getRandom(), Block.UPDATE_CLIENTS);
        } catch (Exception e) {
            throw new AssertionError("schematic round trip failed", e);
        }
        for (BedBuilder.Placed p : result.blocks()) {
            BlockState actual = level.getBlockState(p.pos());
            h.assertValueEqual(actual, p.state(), "state at " + p.pos());
            if (p.isCopycat() && p.cell().isHalf()) {
                BlockEntity be = level.getBlockEntity(p.pos());
                h.assertTrue(be != null, "no half layer block entity at " + p.pos());
                CompoundTag data = be.saveWithoutMetadata(level.registryAccess()).getCompound("material_data");
                checkHalf(h, level, data, BedBuilder.NEGATIVE_LAYERS, p.cell().negLayers(), p.material(), p);
                checkHalf(h, level, data, BedBuilder.POSITIVE_LAYERS, p.cell().posLayers(), p.material2(), p);
            } else if (p.isCopycat()) {
                BlockEntity be = level.getBlockEntity(p.pos());
                h.assertTrue(be != null, "no copycat block entity at " + p.pos());
                CompoundTag saved = be.saveWithoutMetadata(level.registryAccess());
                BlockState material = NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), saved.getCompound("Material"));
                BlockState expected = p.material() != null ? p.material() : AllBlocks.COPYCAT_BASE.getDefaultState();
                h.assertValueEqual(material, expected, "copycat material at " + p.pos() + " (" + p.cell().role() + ")");
            }
            if (p.cell().role() == BedCell.Role.TOP)
                h.assertTrue(p.pos().getY() < 200, "sanity");
        }
    }
}
