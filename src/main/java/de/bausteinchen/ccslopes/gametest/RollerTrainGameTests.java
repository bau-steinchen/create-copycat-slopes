package de.bausteinchen.ccslopes.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.Create;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.actors.roller.RollerBlock;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.trains.bogey.AbstractBogeyBlockEntity;
import com.simibubi.create.content.trains.bogey.StandardBogeyBlock;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageBogey;
import com.simibubi.create.content.trains.entity.CarriageContraption;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNode;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import com.simibubi.create.content.trains.track.TrackMaterial;
import com.simibubi.create.content.trains.track.TrackShape;

import de.bausteinchen.ccslopes.CopycatSlopes;
import de.bausteinchen.ccslopes.convert.PartialConversion;
import de.bausteinchen.ccslopes.convert.PartiallyConverted;
import de.bausteinchen.ccslopes.roller.CurveReplacer;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Drives a real train with a roller and a barrel over a climbing curve. If Steam 'n' Rails is present, the roller runs
 * in its "Replace Tracks" mode, otherwise the test does what our hook into that mode does.
 */
@GameTestHolder(CopycatSlopes.MOD_ID)
@PrefixGameTestTemplate(false)
public class RollerTrainGameTests {
    private static final boolean RAILWAYS = ModList.get().isLoaded("railways");
    /** Number of the "Replace Tracks" mode that Steam 'n' Rails adds. */
    private static final int REPLACE_TRACKS = 3;
    private static final int CURVE_START = 6, CURVE_END = 17, LAST = 23;

    private static TrackMaterial oldTrack() {
        return RAILWAYS ? TrackMaterial.ALL.get(ResourceLocation.fromNamespaceAndPath("railways", "phantom")) : TestTracks.phantom;
    }

    /** One run of a train along the line, from low to high z. */
    private static final class Run {
        final GameTestHelper h;
        final ServerLevel level;
        final BlockPos a, b;
        final int items;
        Train train;
        List<BlockPos> lastGrid = new ArrayList<>();
        int groups;

        Run(GameTestHelper h, int items, boolean primaryAtStart) {
            this.h = h;
            this.level = h.getLevel();
            this.items = items;
            this.a = h.absolutePos(new BlockPos(6, 3, CURVE_START));
            this.b = h.absolutePos(new BlockPos(9, 5, CURVE_END));
            // the straight parts are up to Steam 'n' Rails, so without it they already are the new track
            BlockState track = (RAILWAYS ? oldTrack().getBlock().defaultBlockState() : AllBlocks.TRACK.getDefaultState())
                    .setValue(TrackBlock.SHAPE, TrackShape.ZO);
            for (int z = 0; z < CURVE_START; z++)
                level.setBlock(a.north(CURVE_START - z), track, 3);
            for (int z = CURVE_END + 1; z <= LAST; z++)
                level.setBlock(b.south(z - CURVE_END), track, 3);
            level.setBlock(a, track.setValue(TrackBlock.HAS_BE, true), 3);
            level.setBlock(b, track.setValue(TrackBlock.HAS_BE, true), 3);
            Vec3 axisA = new Vec3(0, 0, 1), axisB = new Vec3(0, 0, -1), up = new Vec3(0, 1, 0);
            BezierConnection curve = new BezierConnection(Couple.create(a, b),
                    Couple.create(Vec3.atBottomCenterOf(a).add(axisA.scale(0.5)), Vec3.atBottomCenterOf(b).add(axisB.scale(0.5))),
                    Couple.create(axisA, axisB), Couple.create(up, up), primaryAtStart, false, oldTrack());
            groups = curve.getTrackItemCost();
            ((TrackBlockEntity) level.getBlockEntity(a)).addConnection(curve);
            ((TrackBlockEntity) level.getBlockEntity(b)).addConnection(curve.secondary());
        }

        BezierConnection curve() {
            return ((TrackBlockEntity) level.getBlockEntity(a)).getConnections().get(b);
        }

        PartialConversion state() {
            return PartiallyConverted.of(curve()).ccslopes$getConversion();
        }

        /**
         * A point on the first straight at the given z, null while Create is still building its track graph. The two
         * axles are looked up one by one: Create puts extra nodes into straight track at some coordinates.
         */
        TravellingPoint pointAt(double z) {
            for (TrackGraph graph : Create.RAILWAYS.trackNetworks.values())
                for (var location : graph.getNodes()) {
                    TrackNode node = graph.locateNode(location);
                    for (var next : graph.getConnectionsFrom(node).entrySet()) {
                        Vec3 from = node.getLocation().getLocation(), to = next.getKey().getLocation().getLocation();
                        if (!next.getValue().isTurn() && Math.abs(from.x - a.getX() - 0.5) < 0.1
                                && Math.abs(from.y - a.getY()) < 0.1 && from.z <= z && to.z > z)
                            return new TravellingPoint(node, next.getKey(), next.getValue(), z - from.z, false);
                    }
                }
            return null;
        }

        private TravellingPoint axle(boolean leading) {
            double half = AllBlocks.SMALL_BOGEY.get().getWheelPointSpacing() / 2;
            return pointAt(a.getZ() - 4 + 0.5 + (leading ? half : -half));
        }

        /** True once the track graph covers the place where the train is built. */
        boolean lineReady() {
            return axle(true) != null && axle(false) != null;
        }

        /** Same steps as Create's station: bogey, a block and a barrel on it, the given rollers side by side in front. */
        void assemble(int rollers) {
            BlockPos bogey = a.north(4).above();
            level.setBlock(bogey, AllBlocks.SMALL_BOGEY.getDefaultState().setValue(StandardBogeyBlock.AXIS, Axis.Z), 3);
            level.setBlock(bogey.above(), Blocks.BARREL.defaultBlockState(), 3);
            for (int left = items, slot = 0; left > 0; left -= 64, slot++)
                ((BaseContainerBlockEntity) level.getBlockEntity(bogey.above()))
                        .setItem(slot, TrackMaterial.ANDESITE.asStack(Math.min(64, left)));
            for (int x = 0; x < rollers; x++) {
                level.setBlock(bogey.offset(x, 0, 1), Blocks.OAK_PLANKS.defaultBlockState(), 3);
                level.setBlock(bogey.offset(x, 0, 2), AllBlocks.MECHANICAL_ROLLER.getDefaultState()
                        .setValue(RollerBlock.FACING, Direction.SOUTH), 3);
            }
            level.addFreshEntity(new SuperGlueEntity(level, new AABB(Vec3.atLowerCornerOf(bogey),
                    Vec3.atLowerCornerOf(bogey.offset(rollers, 2, 2)))));

            CarriageContraption contraption = new CarriageContraption(Direction.NORTH);
            try {
                h.assertTrue(contraption.assemble(level, bogey), "nothing attached");
            } catch (AssemblyException e) {
                throw new AssertionError(e);
            }
            int found = 0;
            for (var block : contraption.getBlocks().values()) {
                if (!AllBlocks.MECHANICAL_ROLLER.has(block.state()))
                    continue;
                found++;
                CompoundTag nbt = block.nbt();
                nbt.put("Filter", TrackMaterial.ANDESITE.asStack().save(level.registryAccess()));
                nbt.putInt("ScrollValue", RAILWAYS ? REPLACE_TRACKS : 0);
            }
            h.assertValueEqual(found, rollers, "rollers on the train");

            TravellingPoint leading = axle(true);
            TrackGraph graph = Create.RAILWAYS.trackNetworks.values().stream()
                    .filter(g -> g.locateNode(leading.node1.getLocation()) == leading.node1).findFirst().orElseThrow();
            CarriageBogey carriageBogey = new CarriageBogey(AllBlocks.SMALL_BOGEY.get(), false,
                    ((AbstractBogeyBlockEntity) level.getBlockEntity(bogey)).getBogeyData(), leading, axle(false));
            Carriage carriage = new Carriage(carriageBogey, null, 0);
            contraption.removeBlocksFromWorld(level, BlockPos.ZERO);
            contraption.expandBoundsAroundAxis(Axis.Y);
            train = new Train(UUID.randomUUID(), UUID.randomUUID(), graph, List.of(carriage), List.of(), false, 0);
            carriage.setContraption(level, contraption);
            Create.RAILWAYS.addTrain(train);
        }

        List<MovementContext> rollers() {
            var entity = train.carriages.getFirst().anyAvailableEntity();
            return entity == null ? List.of()
                    : entity.getContraption().getActors().stream().map(pair -> pair.right)
                            .filter(context -> AllBlocks.MECHANICAL_ROLLER.has(context.state)).toList();
        }

        int itemsLeft() {
            IItemHandler items = train.carriages.getFirst().anyAvailableEntity().getContraption().getStorage().getMountedItems();
            int left = 0;
            for (int i = 0; i < items.getSlots(); i++) {
                ItemStack stack = items.getStackInSlot(i);
                if (stack.is(TrackMaterial.ANDESITE.asStack().getItem()))
                    left += stack.getCount();
            }
            return left;
        }

        /** Straight track that Steam 'n' Rails has replaced, one item each. */
        int straightReplaced() {
            int count = 0;
            for (int z = 0; RAILWAYS && z <= LAST; z++)
                if (z <= CURVE_START && AllBlocks.TRACK.has(level.getBlockState(a.north(CURVE_START - z)))
                        || z >= CURVE_END && AllBlocks.TRACK.has(level.getBlockState(b.south(z - CURVE_END))))
                    count++;
            return count;
        }

        /** What the hook does; Create itself keeps away because the roller is switched off. */
        void tick(double speed) {
            train.speed = speed;
            List<MovementContext> rollers = rollers();
            for (int i = 0; i < rollers.size(); i++) {
                MovementContext context = rollers.get(i);
                if (lastGrid.size() <= i)
                    lastGrid.add(null);
                if (!RAILWAYS)
                    context.disabled = true;
                if (context.position == null || BlockPos.containing(context.position).equals(lastGrid.get(i)))
                    continue;
                lastGrid.set(i, BlockPos.containing(context.position));
                if (!RAILWAYS)
                    CurveReplacer.replaceBelow(context, TrackMaterial.ANDESITE);
            }
            checkNothingAhead(rollers);
        }

        /** Nothing in front of the roller may be converted yet. */
        private void checkNothingAhead(List<MovementContext> rollers) {
            PartialConversion state = state();
            if (state == null || rollers.isEmpty())
                return;
            double roller = rollers.getFirst().position.z;
            for (int g = 0; g < state.groups(); g++) {
                double fromPrimary = (g + 0.5) / state.groups();
                double z = curve().getPosition(curve().isPrimary() ? fromPrimary : 1 - fromPrimary).z;
                h.assertFalse(state.isConverted(g) && z > roller + 1.6, "group at " + z + " converted, roller only at " + roller);
            }
        }

        boolean arrived() {
            return !rollers().isEmpty() && rollers().getFirst().position != null
                    && rollers().getFirst().position.z > b.getZ() + 1.5;
        }

        void end() {
            var entity = train.carriages.getFirst().anyAvailableEntity();
            if (entity != null)
                entity.discard();
            Create.RAILWAYS.removeTrain(train.id);
            h.succeed();
        }
    }

    private static void drive(GameTestHelper h, double speed, int items, boolean primaryAtStart, int rollers) {
        Run run = new Run(h, items, primaryAtStart);
        int[] partial = { 0 };
        boolean[] done = { false };
        h.onEachTick(() -> {
            if (done[0])
                return;
            if (run.train == null) {
                if (h.getTick() > 5 && run.lineReady())
                    run.assemble(rollers);
                return;
            }
            run.tick(speed);
            if (run.state() != null)
                partial[0]++;
            if (!run.arrived())
                return;
            done[0] = true;
            int straight = run.straightReplaced();
            int expected = Math.min(items - straight, run.groups);
            h.assertFalse(run.train.derailed, "train derailed");
            h.assertTrue(run.train.graph != null, "train lost its track");
            h.assertTrue(partial[0] > 0, "the curve never was in progress");
            h.assertValueEqual(items - run.itemsLeft(), expected + straight, "tracks used of " + run.groups + " and " + straight);
            if (expected == run.groups) {
                h.assertTrue(run.state() == null, "gaps left: " + run.state());
                h.assertValueEqual(run.curve().getMaterial(), TrackMaterial.ANDESITE, "material");
            } else {
                h.assertValueEqual(run.curve().getMaterial(), oldTrack(), "material");
                for (int i = 0; i < run.groups; i++)
                    h.assertValueEqual(run.state().isConverted(primaryAtStart ? i : run.groups - 1 - i), i < expected,
                            "group " + i + " from the start of the train's way");
            }
            run.end();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void slowTrainReplacesCurve(GameTestHelper h) {
        drive(h, 0.15, 64, true, 1);
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void fastTrainLeavesNoGaps(GameTestHelper h) {
        drive(h, 1.4, 64, true, 1);
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void fastTrainFromTheOtherEnd(GameTestHelper h) {
        drive(h, 1.15, 64, false, 1);
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void curveLaidFromTheOtherEnd(GameTestHelper h) {
        drive(h, 0.4, 64, false, 1);
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void runningOutOfTracks(GameTestHelper h) {
        drive(h, 0.4, 4, true, 1);
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void rollersSideBySidePayOnce(GameTestHelper h) {
        drive(h, 0.4, 64, false, 2);
    }
}
