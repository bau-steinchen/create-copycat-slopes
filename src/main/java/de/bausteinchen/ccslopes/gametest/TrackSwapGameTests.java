package de.bausteinchen.ccslopes.gametest;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNodeLocation;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;

import de.bausteinchen.ccslopes.CopycatSlopes;
import de.bausteinchen.ccslopes.convert.TrackSwap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Swapping track blocks without Create noticing, no train needed. */
@GameTestHolder(CopycatSlopes.MOD_ID)
@PrefixGameTestTemplate(false)
public class TrackSwapGameTests {

    private static BlockState old(TrackShape shape) {
        return TestTracks.phantom.getBlock().defaultBlockState().setValue(TrackBlock.SHAPE, shape);
    }

    private static List<BlockPos> build(GameTestHelper h, TrackShape shape, BlockPos start, Vec3i step, int count) {
        List<BlockPos> line = IntStream.range(0, count).mapToObj(i -> h.absolutePos(start.offset(step.multiply(i)))).toList();
        line.forEach(pos -> h.getLevel().setBlock(pos, old(shape), 3));
        return line;
    }

    /** Net ids of the nodes near the line; Create gives a node a new one whenever it measures the line anew. */
    private static Set<Integer> nodes(ServerLevel level, List<BlockPos> line) {
        return Create.RAILWAYS.trackNetworks.values().stream().flatMap(graph -> graph.getNodes().stream()
                .filter(location -> isNear(level, location, line)).map(location -> graph.locateNode(location).getNetId()))
                .collect(Collectors.toSet());
    }

    private static boolean isNear(ServerLevel level, TrackNodeLocation location, List<BlockPos> line) {
        Vec3 at = location.getLocation();
        return location.getDimension() == level.dimension()
                && line.stream().anyMatch(pos -> Vec3.atBottomCenterOf(pos).distanceTo(at) < 1.3);
    }

    private static void swapsUnnoticed(GameTestHelper h, List<BlockPos> line) {
        ServerLevel level = h.getLevel();
        Block track = AllBlocks.TRACK.get();
        Set<Integer>[] before = new Set[1];
        h.runAfterDelay(5, () -> {
            before[0] = nodes(level, line);
            h.assertTrue(before[0].size() >= 2, "Create did not find the line");
            for (BlockPos pos : line) {
                BlockState old = level.getBlockState(pos);
                h.assertTrue(TrackSwap.swap(level, pos, track), "not swapped");
                h.assertValueEqual(level.getBlockState(pos), track.withPropertiesOf(old), "block");
                h.assertFalse(TrackSwap.swap(level, pos, track), "swapped twice");
            }
            h.assertValueEqual(nodes(level, line), before[0], "nodes right after the swap");
        });
        h.runAfterDelay(10, () -> {
            h.assertValueEqual(nodes(level, line), before[0], "nodes some ticks later");
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void rampsAreSwapped(GameTestHelper h) {
        swapsUnnoticed(h, build(h, TrackShape.AS, new BlockPos(5, 3, 3), new Vec3i(0, 1, 1), 6));
    }

    @GameTest(template = "empty")
    public static void diagonalsAreSwapped(GameTestHelper h) {
        swapsUnnoticed(h, build(h, TrackShape.ND, new BlockPos(12, 3, 3), new Vec3i(-1, 0, 1), 6));
    }

    /** Afterwards Create has to handle the swapped track like any other. */
    @GameTest(template = "empty")
    public static void swappedTrackCanBeBrokenAndPlaced(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        List<BlockPos> line = build(h, TrackShape.XO, new BlockPos(3, 3, 5), new Vec3i(1, 0, 0), 9);
        BlockPos middle = line.get(4);
        TrackNodeLocation first = new TrackNodeLocation(Vec3.atBottomCenterOf(line.getFirst()).add(-0.5, 0, 0)).in(level);
        TrackNodeLocation last = new TrackNodeLocation(Vec3.atBottomCenterOf(line.getLast()).add(0.5, 0, 0)).in(level);
        h.runAfterDelay(5, () -> {
            h.assertTrue(connected(level, first, last), "line is not connected");
            line.forEach(pos -> TrackSwap.swap(level, pos, AllBlocks.TRACK.get()));
            h.assertTrue(connected(level, first, last), "line is not connected after the swap");
            level.destroyBlock(middle, false);
        });
        h.runAfterDelay(10, () -> {
            h.assertFalse(connected(level, first, last), "still connected without the middle");
            level.setBlock(middle, AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE, TrackShape.XO), 3);
        });
        h.runAfterDelay(15, () -> {
            h.assertTrue(connected(level, first, last), "line is not connected again");
            h.succeed();
        });
    }

    private static boolean connected(ServerLevel level, TrackNodeLocation a, TrackNodeLocation b) {
        TrackGraph graph = Create.RAILWAYS.getGraph(level, a);
        return graph != null && graph.locateNode(b) != null;
    }

    /** Create adds a placed track one tick later. A swap in between must not prevent that. */
    @GameTest(template = "empty")
    public static void freshTrackStillJoinsTheGraph(GameTestHelper h) {
        List<BlockPos> line = build(h, TrackShape.ZO, new BlockPos(5, 3, 3), new Vec3i(0, 0, 1), 3);
        line.forEach(pos -> h.assertTrue(TrackSwap.swap(h.getLevel(), pos, AllBlocks.TRACK.get()), "not swapped"));
        h.runAfterDelay(5, () -> {
            h.assertTrue(nodes(h.getLevel(), line).size() >= 2, "Create did not find the line");
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void specialTracksAreRefused(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(new BlockPos(5, 3, 5));
        Block track = AllBlocks.TRACK.get();
        h.assertFalse(TrackSwap.isPossible(level, pos, track), "air");
        level.setBlock(pos, old(TrackShape.TN), 2);
        h.assertFalse(TrackSwap.isPossible(level, pos, track), "portal track");
        level.setBlock(pos, AllBlocks.TRACK.getDefaultState(), 2);
        h.assertFalse(TrackSwap.isPossible(level, pos, track), "same track");
        h.succeed();
    }
}
