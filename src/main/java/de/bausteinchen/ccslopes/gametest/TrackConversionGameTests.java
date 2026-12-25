package de.bausteinchen.ccslopes.gametest;

import java.util.UUID;
import java.util.stream.IntStream;

import com.mojang.authlib.GameProfile;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import com.simibubi.create.content.trains.track.TrackMaterial;
import com.simibubi.create.content.trains.track.TrackShape;

import de.bausteinchen.ccslopes.CopycatSlopes;
import de.bausteinchen.ccslopes.convert.PartialConversion;
import de.bausteinchen.ccslopes.convert.PartiallyConverted;
import de.bausteinchen.ccslopes.convert.TrackConversion;
import de.bausteinchen.ccslopes.convert.TrackConversion.Payment;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Converting a curve to another track material piece by piece: storage, both ends, completion and item costs. */
@GameTestHolder(CopycatSlopes.MOD_ID)
@PrefixGameTestTemplate(false)
public class TrackConversionGameTests {

    private record Curve(ServerLevel level, BlockPos a, BlockPos b) {
        TrackBlockEntity beA() {
            return (TrackBlockEntity) level.getBlockEntity(a);
        }

        TrackBlockEntity beB() {
            return (TrackBlockEntity) level.getBlockEntity(b);
        }

        /** Seen from a, the primary end. */
        BezierConnection fromA() {
            return beA().getConnections().get(b);
        }

        BezierConnection fromB() {
            return beB().getConnections().get(a);
        }

        PartialConversion stateA() {
            return PartiallyConverted.of(fromA()).ccslopes$getConversion();
        }

        PartialConversion stateB() {
            return PartiallyConverted.of(fromB()).ccslopes$getConversion();
        }

        int convertFromA(TrackMaterial target, int firstSegment, int endSegment) {
            return TrackConversion.convertSegments(level, a, b, target, range(firstSegment, endSegment), Payment.FREE);
        }
    }

    private static int[] range(int from, int to) {
        return IntStream.range(from, to).toArray();
    }

    /** 4 up over 16 forward, 3 to the side; the curve has the given material, the blocks at its ends are andesite. */
    private static Curve build(GameTestHelper h, TrackMaterial material) {
        ServerLevel level = h.getLevel();
        BlockPos a = h.absolutePos(new BlockPos(4, 2, 1));
        BlockPos b = h.absolutePos(new BlockPos(7, 6, 17));
        BlockState track = AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE, TrackShape.ZO)
                .setValue(TrackBlock.HAS_BE, true);
        level.setBlock(a, track, 3);
        level.setBlock(b, track, 3);
        Vec3 axisA = new Vec3(0, 0, 1), axisB = new Vec3(0, 0, -1), up = new Vec3(0, 1, 0);
        BezierConnection curve = new BezierConnection(Couple.create(a, b),
                Couple.create(Vec3.atBottomCenterOf(a).add(axisA.scale(0.5)), Vec3.atBottomCenterOf(b).add(axisB.scale(0.5))),
                Couple.create(axisA, axisB), Couple.create(up, up), true, false, material);
        Curve out = new Curve(level, a, b);
        out.beA().addConnection(curve);
        out.beB().addConnection(curve.secondary());
        return out;
    }

    private static TrackBlockEntity reload(TrackBlockEntity be, CompoundTag tag) {
        TrackBlockEntity copy = new TrackBlockEntity(be.getType(), be.getBlockPos(), be.getBlockState());
        copy.setLevel(be.getLevel());
        copy.loadWithComponents(tag, be.getLevel().registryAccess());
        return copy;
    }

    private static PartialConversion state(TrackBlockEntity be, BlockPos other) {
        return PartiallyConverted.of(be.getConnections().get(other)).ccslopes$getConversion();
    }

    /** World save, client packet and schematic all carry the state, and so do copies of the curve. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void conversionSurvivesSaving(GameTestHelper h) {
        Curve c = build(h, TestTracks.phantom);
        h.assertValueEqual(c.convertFromA(TrackMaterial.ANDESITE, 4, 10), 3, "converted groups");
        PartialConversion expected = c.stateA();
        h.assertValueEqual(expected.convertedCount(), 3, "stored groups");
        for (int g = 0; g < expected.groups(); g++)
            h.assertValueEqual(expected.isConverted(g), g >= 2 && g < 5, "group " + g);

        var registries = c.level().registryAccess();
        CompoundTag schematic = new CompoundTag();
        c.beA().writeSafe(schematic, registries);
        h.assertValueEqual(state(reload(c.beA(), c.beA().saveWithoutMetadata(registries)), c.b()), expected, "after saving");
        h.assertValueEqual(state(reload(c.beA(), c.beA().getUpdateTag(registries)), c.b()), expected, "in the client packet");
        h.assertValueEqual(state(reload(c.beA(), schematic), c.b()), expected, "in a schematic");
        h.assertValueEqual(state(reload(c.beB(), c.beB().saveWithoutMetadata(registries)), c.a()), expected, "other end after saving");
        h.assertValueEqual(PartiallyConverted.of(c.fromA().clone()).ccslopes$getConversion(), expected, "clone");
        h.assertValueEqual(c.fromA().getMaterial(), TestTracks.phantom, "material while in progress");
        h.succeed();
    }

    /** Converting from either end changes the same piece of track and both ends always agree. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void bothEndsStayInSync(GameTestHelper h) {
        Curve c = build(h, TestTracks.phantom);
        int groups = c.fromA().getTrackItemCost();
        h.assertValueEqual(c.convertFromA(TrackMaterial.ANDESITE, 0, 1), 1, "first group from a");
        h.assertValueEqual(TrackConversion.convertSegments(c.level(), c.b(), c.a(), TrackMaterial.ANDESITE, range(0, 1), Payment.FREE), 1,
                "first group from b");
        h.assertTrue(c.stateA().isConverted(0) && c.stateA().isConverted(groups - 1), "wrong groups: " + c.stateA());
        h.assertValueEqual(c.stateA().convertedCount(), 2, "converted groups");
        h.assertValueEqual(c.stateB(), c.stateA(), "other end");
        h.assertValueEqual(c.convertFromA(TrackMaterial.ANDESITE, 0, 2), 0, "converting again");

        // an end that lost its curve gets it back from the other one, including the state
        PartialConversion before = c.stateA();
        c.beB().getConnections().clear();
        c.beA().validateConnections();
        h.assertValueEqual(c.stateB(), before, "restored end");
        h.succeed();
    }

    /** The last piece turns the curve into a normal one with the new material. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void completionSetsMaterial(GameTestHelper h) {
        Curve c = build(h, TestTracks.phantom);
        int segments = c.fromA().getSegmentCount(), groups = c.fromA().getTrackItemCost();
        int first = c.convertFromA(TrackMaterial.ANDESITE, 0, segments / 2);
        h.assertTrue(c.stateA() != null, "finished too early");
        int second = c.convertFromA(TrackMaterial.ANDESITE, 0, segments);
        h.assertValueEqual(first + second, groups, "tracks used in total");
        for (BezierConnection end : new BezierConnection[] { c.fromA(), c.fromB() }) {
            h.assertValueEqual(end.getMaterial(), TrackMaterial.ANDESITE, "material");
            h.assertTrue(PartiallyConverted.of(end).ccslopes$getConversion() == null, "state not cleared");
            h.assertFalse(end.write(BlockPos.ZERO).contains(TrackConversion.NBT_KEY), "state still saved");
        }
        h.succeed();
    }

    /** With too few items only the first pieces are converted, and refused curves never ask for items. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void paymentLimitsConversion(GameTestHelper h) {
        Curve c = build(h, TestTracks.phantom);
        int[] backwards = IntStream.range(0, 10).map(i -> 9 - i).toArray();
        int converted = TrackConversion.convertSegments(c.level(), c.a(), c.b(), TrackMaterial.ANDESITE, backwards, needed -> {
            h.assertValueEqual(needed, 5, "items asked for");
            return 2;
        });
        h.assertValueEqual(converted, 2, "converted groups");
        h.assertTrue(c.stateA().isConverted(4) && c.stateA().isConverted(3), "not the first ones: " + c.stateA());
        Payment never = needed -> {
            throw new AssertionError("asked for " + needed + " items");
        };
        TrackConversion.convertSegments(c.level(), c.a(), c.b(), TrackMaterial.ANDESITE, range(6, 10), never);
        TrackConversion.convertSegments(c.level(), c.a(), c.b(), TestTracks.narrow, range(0, 10), never);
        h.succeed();
    }

    /** Only one target material per curve, only the same gauge, and an outside change of the whole curve wins. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void unsuitableMaterialsAreRefused(GameTestHelper h) {
        Curve c = build(h, TrackMaterial.ANDESITE);
        h.assertValueEqual(c.convertFromA(TrackMaterial.ANDESITE, 0, 4), 0, "same material");
        h.assertValueEqual(c.convertFromA(TestTracks.narrow, 0, 4), 0, "other gauge");
        h.assertTrue(c.stateA() == null, "refused conversion left a state");
        h.assertValueEqual(c.convertFromA(TestTracks.phantom, 0, 4), 2, "universal track on standard gauge");
        h.assertValueEqual(TrackConversion.convertSegments(c.level(), c.a(), c.a().above(50), TestTracks.phantom, range(0, 4), Payment.FREE), 0,
                "missing curve");
        c.fromA().setMaterial(TestTracks.phantom);
        h.assertTrue(c.stateA() == null, "state left after the whole curve was replaced");
        h.succeed();
    }

    /** Broken or foreign data leaves a normal curve behind. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void brokenStateIsIgnored(GameTestHelper h) {
        Curve c = build(h, TestTracks.phantom);
        c.convertFromA(TrackMaterial.ANDESITE, 0, 4);
        var registries = c.level().registryAccess();
        for (String broken : new String[] { "target", "gauge", "groups", "size", "bits" }) {
            CompoundTag tag = c.beA().saveWithoutMetadata(registries);
            CompoundTag state = tag.getList("Connections", Tag.TAG_COMPOUND).getCompound(0).getCompound(TrackConversion.NBT_KEY);
            h.assertFalse(state.isEmpty(), "no saved state");
            switch (broken) {
                case "target" -> state.putString("Target", "railways:not_there");
                case "gauge" -> state.putString("Target", TestTracks.narrow.id.toString());
                case "groups" -> state.putInt("Groups", -1);
                case "size" -> state.putInt("Groups", 60);
                default -> state.putLongArray("Converted", new long[] { -1L });
            }
            TrackBlockEntity loaded = reload(c.beA(), tag);
            h.assertTrue(state(loaded, c.b()) == null, "accepted broken " + broken);
            h.assertValueEqual(loaded.getConnections().get(c.b()).getMaterial(), TestTracks.phantom, "material, broken " + broken);
        }
        h.succeed();
    }

    /** Broken curves drop what they are made of, from either end. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void dropsAreSplit(GameTestHelper h) {
        Curve c = build(h, TestTracks.phantom);
        int groups = c.fromA().getTrackItemCost();
        h.assertValueEqual(c.convertFromA(TrackMaterial.ANDESITE, 0, 10), 5, "converted groups");
        for (BezierConnection end : new BezierConnection[] { c.fromA(), c.fromB() }) {
            AABB area = end.getBounds().inflate(2);
            end.spawnItems(c.level());
            int andesite = 0, phantom = 0;
            for (ItemEntity item : c.level().getEntitiesOfClass(ItemEntity.class, area)) {
                if (item.getItem().is(TrackMaterial.ANDESITE.asStack().getItem())) {
                    andesite += item.getItem().getCount();
                    double fromStart = item.position().distanceTo(Vec3.atCenterOf(c.a()));
                    h.assertTrue(fromStart < 7, "new track dropped at the old part, " + fromStart + " away");
                } else if (item.getItem().is(TestTracks.phantom.asStack().getItem())) {
                    phantom += item.getItem().getCount();
                }
                item.discard();
            }
            h.assertValueEqual(andesite, 5, "new tracks, primary " + end.isPrimary());
            h.assertValueEqual(phantom, groups - 5, "old tracks, primary " + end.isPrimary());
        }
        h.succeed();
    }

    /** Dismantling with a wrench gives the same split. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void wrenchedItemsAreSplit(GameTestHelper h) {
        Curve c = build(h, TestTracks.phantom);
        c.convertFromA(TrackMaterial.ANDESITE, 0, 10);
        FakePlayer player = FakePlayerFactory.get(c.level(), new GameProfile(UUID.randomUUID(), "ccs-gametest"));
        c.fromB().addItemsToPlayer(player);
        h.assertValueEqual(player.getInventory().countItem(TrackMaterial.ANDESITE.asStack().getItem()), 5, "new tracks");
        h.assertValueEqual(player.getInventory().countItem(TestTracks.phantom.asStack().getItem()),
                c.fromA().getTrackItemCost() - 5, "old tracks");
        h.succeed();
    }

    /** The schematicannon needs both materials, plus the track block at the end itself. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void schematicCostIsSplit(GameTestHelper h) {
        for (TrackMaterial old : new TrackMaterial[] { TestTracks.phantom, TrackMaterial.ANDESITE }) {
            TrackMaterial target = old == TrackMaterial.ANDESITE ? TestTracks.phantom : TrackMaterial.ANDESITE;
            h.getLevel().removeBlock(h.absolutePos(new BlockPos(4, 2, 1)), false);
            h.getLevel().removeBlock(h.absolutePos(new BlockPos(7, 6, 17)), false);
            Curve c = build(h, old);
            int groups = c.fromA().getTrackItemCost();
            c.convertFromA(target, 0, 10);
            int phantom = old == TestTracks.phantom ? groups - 5 : 5;
            ItemRequirement cost = AllBlocks.TRACK.get().getRequiredItems(c.beA().getBlockState(), c.beA());
            h.assertValueEqual(count(cost, TestTracks.phantom), phantom, "phantom tracks, old " + old.id);
            h.assertValueEqual(count(cost, TrackMaterial.ANDESITE), groups - phantom + 1, "andesite tracks, old " + old.id);
            // the secondary end only costs its own block
            ItemRequirement other = AllBlocks.TRACK.get().getRequiredItems(c.beB().getBlockState(), c.beB());
            h.assertValueEqual(count(other, TrackMaterial.ANDESITE), 1, "other end");
            h.assertValueEqual(count(other, TestTracks.phantom), 0, "other end");
        }
        h.succeed();
    }

    private static int count(ItemRequirement cost, TrackMaterial material) {
        Item item = material.asStack().getItem();
        return cost.getRequiredItems().stream().filter(r -> r.stack.is(item)).mapToInt(r -> r.stack.getCount()).sum();
    }
}
