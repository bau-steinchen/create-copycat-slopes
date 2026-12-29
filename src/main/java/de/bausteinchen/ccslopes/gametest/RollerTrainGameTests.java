package de.bausteinchen.ccslopes.gametest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.IntStream;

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
import com.simibubi.create.content.trains.graph.DimensionPalette;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNode;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import com.simibubi.create.content.trains.signal.SignalBlockEntity;
import com.simibubi.create.content.trains.station.GlobalStation;
import com.simibubi.create.content.trains.station.StationBlockEntity;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import com.simibubi.create.content.trains.track.TrackMaterial;
import com.simibubi.create.content.trains.track.TrackShape;
import com.simibubi.create.foundation.item.ItemHelper;

import de.bausteinchen.ccslopes.CCSConfig;
import de.bausteinchen.ccslopes.CopycatSlopes;
import de.bausteinchen.ccslopes.compat.railways.TrackReplaceHook;
import de.bausteinchen.ccslopes.convert.PartialConversion;
import de.bausteinchen.ccslopes.convert.PartiallyConverted;
import de.bausteinchen.ccslopes.convert.TrackConversion;
import de.bausteinchen.ccslopes.convert.TrackEdges;
import de.bausteinchen.ccslopes.roller.TrackReplacer;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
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
    /** Points looked at to measure along a curve. */
    private static final int CURVE_STEPS = 400;
    /** A roller works half a block ahead of the point it touches, plus some room for the 0.1 block sampling. */
    private static final double ROLLER_REACH = 0.5 + 0.2;

    private static TrackMaterial oldTrack() {
        return RAILWAYS ? TrackMaterial.ALL.get(ResourceLocation.fromNamespaceAndPath("railways", "phantom")) : TestTracks.plain;
    }

    /** One run of a train along the line, from low to high z. */
    private static final class Run {
        final GameTestHelper h;
        final ServerLevel level;
        final BlockPos a, b;
        final int items;
        /** Fill the rest of the storage with something else. */
        boolean full;
        /** Groups at the start of the way that were converted before the train came, for nothing. */
        int alreadyConverted;
        boolean turnsEast;
        Train train;
        List<BlockPos> lastGrid = new ArrayList<>();
        int groups;

        /** Straight, diagonal and crossing track on the way, without the curve. */
        final List<BlockPos> line = new ArrayList<>();
        /** The track graph when the train started. */
        TrackGraph graph;
        Set<Object> graphParts;

        /** A climbing curve between two straight parts. */
        Run(GameTestHelper h, int items, boolean primaryAtStart) {
            this(h, items, new BlockPos(6, 3, CURVE_START), new BlockPos(9, 5, CURVE_END));
            BlockState track = oldTrack().getBlock().defaultBlockState().setValue(TrackBlock.SHAPE, TrackShape.ZO);
            for (int z = 1; z <= LAST - CURVE_END; z++)
                place(b.south(z), track);
            Vec3 back = new Vec3(0, 0, -1);
            connect(track, Vec3.atBottomCenterOf(b).add(back.scale(0.5)), back, primaryAtStart);
        }

        private Run(GameTestHelper h, int items, BlockPos a, BlockPos b) {
            this.h = h;
            this.level = h.getLevel();
            this.items = items;
            this.a = h.absolutePos(a);
            this.b = h.absolutePos(b);
            for (int z = CURVE_START; z > 0; z--)
                place(this.a.north(z), oldTrack().getBlock().defaultBlockState().setValue(TrackBlock.SHAPE, TrackShape.ZO));
        }

        /** A flat turn by 45 degrees, then diagonal track. */
        static Run diagonal(GameTestHelper h, int items) {
            Run run = new Run(h, items, new BlockPos(4, 3, CURVE_START), new BlockPos(7, 3, 13));
            BlockState track = oldTrack().getBlock().defaultBlockState().setValue(TrackBlock.SHAPE, TrackShape.PD);
            for (int i = 1; i <= 9; i++)
                run.place(run.b.offset(i, 0, i), track);
            run.connect(track, Vec3.atBottomCenterOf(run.b).add(-0.5, 0, -0.5), new Vec3(-1, 0, -1).normalize(), true);
            return run;
        }

        /** A flat quarter turn of 29 blocks, the longest way without any track block. */
        static Run longTurn(GameTestHelper h, int items, boolean primaryAtStart) {
            Run run = new Run(h, items, new BlockPos(6, 3, CURVE_START), new BlockPos(35, 3, CURVE_START + 29));
            run.turnsEast = true;
            BlockState track = oldTrack().getBlock().defaultBlockState().setValue(TrackBlock.SHAPE, TrackShape.XO);
            for (int x = 1; x <= 8; x++)
                run.place(run.b.east(x), track);
            Vec3 back = new Vec3(-1, 0, 0);
            run.connect(track, Vec3.atBottomCenterOf(run.b).add(back.scale(0.5)), back, primaryAtStart);
            return run;
        }

        private void place(BlockPos pos, BlockState track) {
            level.setBlock(pos, track, 3);
            line.add(pos);
        }

        private void connect(BlockState trackAtEnd, Vec3 end, Vec3 axisB, boolean primaryAtStart) {
            place(a, oldTrack().getBlock().defaultBlockState().setValue(TrackBlock.SHAPE, TrackShape.ZO).setValue(TrackBlock.HAS_BE, true));
            place(b, trackAtEnd.setValue(TrackBlock.HAS_BE, true));
            line.sort(Comparator.<BlockPos>comparingInt(BlockPos::getZ).thenComparingInt(BlockPos::getX));
            Vec3 axisA = new Vec3(0, 0, 1), up = new Vec3(0, 1, 0);
            BezierConnection curve = new BezierConnection(Couple.create(a, b),
                    Couple.create(Vec3.atBottomCenterOf(a).add(axisA.scale(0.5)), end),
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

        /**
         * True once Create is done with the track graph. Each track block adds itself in a scheduled tick, which takes
         * longer in chunks that were just loaded.
         */
        boolean lineReady() {
            return line.stream().noneMatch(pos -> level.getBlockTicks().hasScheduledTick(pos, level.getBlockState(pos).getBlock()))
                    && axle(true) != null && axle(false) != null;
        }

        /** Same steps as Create's station: bogey, a block and a barrel on it, the given rollers side by side in front. */
        void assemble(int rollers) {
            BlockPos bogey = a.north(4).above();
            level.setBlock(bogey, AllBlocks.SMALL_BOGEY.getDefaultState().setValue(StandardBogeyBlock.AXIS, Axis.Z), 3);
            level.setBlock(bogey.above(), Blocks.BARREL.defaultBlockState(), 3);
            for (int left = items, slot = 0; left > 0; left -= 64, slot++)
                ((BaseContainerBlockEntity) level.getBlockEntity(bogey.above()))
                        .setItem(slot, TrackMaterial.ANDESITE.asStack(Math.min(64, left)));
            for (int slot = (items + 63) / 64; full && slot < 27; slot++)
                ((BaseContainerBlockEntity) level.getBlockEntity(bogey.above())).setItem(slot, new ItemStack(Items.DIRT, 64));
            for (int x = 0; x < rollers; x++) {
                level.setBlock(bogey.offset(x, 0, 1), Blocks.OAK_PLANKS.defaultBlockState(), 3);
                level.setBlock(bogey.offset(x, 0, 2), AllBlocks.MECHANICAL_ROLLER.getDefaultState()
                        .setValue(RollerBlock.FACING, Direction.SOUTH), 3);
            }
            level.addFreshEntity(new SuperGlueEntity(level, new AABB(Vec3.atLowerCornerOf(bogey),
                    Vec3.atLowerCornerOf(bogey.offset(rollers, 2, 2)))));

            CarriageContraption contraption = new CarriageContraption(Direction.NORTH);
            contraption.blockConductors.replace(none -> true); // for schedules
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
            graph = Create.RAILWAYS.trackNetworks.values().stream()
                    .filter(g -> g.locateNode(leading.node1.getLocation()) == leading.node1).findFirst().orElseThrow();
            CarriageBogey carriageBogey = new CarriageBogey(AllBlocks.SMALL_BOGEY.get(), false,
                    ((AbstractBogeyBlockEntity) level.getBlockEntity(bogey)).getBogeyData(), leading, axle(false));
            Carriage carriage = new Carriage(carriageBogey, null, 0);
            contraption.removeBlocksFromWorld(level, BlockPos.ZERO);
            contraption.expandBoundsAroundAxis(Axis.Y);
            train = new Train(UUID.randomUUID(), UUID.randomUUID(), graph, List.of(carriage), List.of(), false, 0);
            carriage.setContraption(level, contraption);
            Create.RAILWAYS.addTrain(train);
            graphParts = partsOfGraph();
        }

        List<MovementContext> rollers() {
            var entity = train.carriages.getFirst().anyAvailableEntity();
            return entity == null ? List.of()
                    : entity.getContraption().getActors().stream().map(pair -> pair.right)
                            .filter(context -> AllBlocks.MECHANICAL_ROLLER.has(context.state)).toList();
        }

        /** Tracks of one material in the storage of the train. */
        int stored(TrackMaterial material) {
            IItemHandler items = train.carriages.getFirst().anyAvailableEntity().getContraption().getStorage().getMountedItems();
            int left = 0;
            for (int i = 0; i < items.getSlots(); i++) {
                ItemStack stack = items.getStackInSlot(i);
                if (stack.is(material.asStack().getItem()))
                    left += stack.getCount();
            }
            return left;
        }

        /** Tracks of one material lying around. They may have fallen down from the line. */
        int dropped(TrackMaterial material) {
            return level.getEntitiesOfClass(ItemEntity.class, new AABB(a).expandTowards(0, 0, 20).inflate(8, 20, 8),
                    e -> e.getItem().is(material.asStack().getItem())).stream().mapToInt(e -> e.getItem().getCount()).sum();
        }

        /** Track blocks that have been replaced, one item each. */
        int straightReplaced() {
            return (int) line.stream().filter(this::isNew).count();
        }

        boolean isNew(BlockPos pos) {
            return AllBlocks.TRACK.has(level.getBlockState(pos));
        }

        /** Nodes, edges, signals and stations of the train's track graph, as objects. */
        private Set<Object> partsOfGraph() {
            Set<Object> parts = Collections.newSetFromMap(new IdentityHashMap<>());
            for (var location : graph.getNodes()) {
                parts.add(graph.locateNode(location));
                parts.addAll(graph.getConnectionsFrom(graph.locateNode(location)).values());
            }
            for (EdgePointType<?> type : EdgePointType.TYPES.values())
                parts.addAll(graph.getPoints(type));
            return parts;
        }

        /** The train must not notice anything of the replacement. */
        private void checkLineUntouched() {
            h.assertFalse(train.derailed, "train derailed");
            h.assertTrue(train.graph == graph, "train lost its track graph");
            h.assertValueEqual(partsOfGraph(), graphParts, "track graph");
        }

        /** Edges have the new material if and only if there is no old track left on them, in both directions. */
        void checkEdgeMaterials() {
            for (Object part : partsOfGraph()) {
                if (!(part instanceof TrackEdge edge))
                    continue;
                boolean isNew = edge.isTurn() ? curve().getMaterial() == TrackMaterial.ANDESITE
                        : IntStream.range(0, 20).allMatch(i -> isNew(TrackEdges.trackAt(level, edge, (i + 0.5) / 20)));
                h.assertValueEqual(edge.getTrackMaterial(), isNew ? TrackMaterial.ANDESITE : oldTrack(),
                        "material of the edge at " + edge.getPosition(null, 0.5));
            }
        }

        /** What the hook does; Create itself keeps away because the roller is switched off. */
        void tick(double speed) {
            if (speed > 0)
                train.speed = speed;
            if (CCSConfig.smoothTrackReplace())
                checkLineUntouched();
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
                if (RAILWAYS)
                    continue;
                TrackReplacer.replaceBelow(context, TrackMaterial.ANDESITE, CCSConfig.piecewiseTrackReplace(),
                        CCSConfig.smoothTrackReplace());
                if (!CCSConfig.piecewiseTrackReplace() && context.position.z > a.getZ())
                    replaceWhole(context);
            }
            checkNothingAhead(rollers);
            if (turnsEast)
                checkClientFollows(rollers);
        }

        /** Stands in for Steam 'n' Rails when it replaces a whole curve. */
        private void replaceWhole(MovementContext context) {
            if (curve().getMaterial() == TrackMaterial.ANDESITE)
                return;
            ItemHelper.extract(context.contraption.getStorage().getMountedItems(),
                    stack -> stack.is(TrackMaterial.ANDESITE.asStack().getItem()), groups, false);
            TrackReplaceHook.replaceCurve(curve(), TrackMaterial.ANDESITE, context);
            // the other end, which Steam 'n' Rails would ask again when the roller gets there
            BezierConnection otherEnd = ((TrackBlockEntity) level.getBlockEntity(b)).getConnections().get(a);
            TrackReplaceHook.replaceCurve(otherEnd, TrackMaterial.ANDESITE, context);
        }

        /**
         * Nothing in front of the rollers may be converted yet. Measured along the curve: in a turn, rollers side by
         * side have different coordinates on any single axis, and the curve parameter does not rise evenly.
         */
        private void checkNothingAhead(List<MovementContext> rollers) {
            PartialConversion state = state();
            if (state == null)
                return;
            BezierConnection curve = curve();
            double roller = rollers.stream().filter(context -> context.position != null)
                    .mapToDouble(context -> alongCurve(curve, context.position)).max().orElse(Double.NaN);
            if (Double.isNaN(roller))
                return;
            int segments = curve.getSegmentCount();
            for (int g = 0; g < state.groups(); g++) {
                if ((curve.isPrimary() ? g : state.groups() - 1 - g) < alreadyConverted || !state.isConverted(g))
                    continue;
                // the first segment of the group on the way of the train; with an odd count the last group has only one
                int first = curve.isPrimary() ? 2 * g : Math.max(0, segments - 2 - 2 * g);
                double start = lengthUpTo(curve, curve.getSegmentT(first));
                h.assertFalse(start > roller + ROLLER_REACH, "group from " + start + " along the curve converted, roller only at " + roller);
            }
        }

        /** Blocks from the start of the curve to the point next to the given position, negative before the curve. */
        private double alongCurve(BezierConnection curve, Vec3 pos) {
            int closest = IntStream.rangeClosed(0, CURVE_STEPS).boxed()
                    .min(Comparator.comparingDouble(i -> curve.getPosition(i / (double) CURVE_STEPS).distanceToSqr(pos))).orElseThrow();
            // all lines start in positive z direction
            return closest == 0 ? Math.min(0, pos.z - curve.getPosition(0).z) : lengthUpTo(curve, closest / (double) CURVE_STEPS);
        }

        private static double lengthUpTo(BezierConnection curve, double t) {
            double length = 0;
            Vec3 last = curve.getPosition(0);
            for (int i = 1; i <= CURVE_STEPS; i++) {
                Vec3 next = curve.getPosition(t * i / CURVE_STEPS);
                length += next.distanceTo(last);
                last = next;
            }
            return length;
        }

        /** Players must see the new track right behind the roller: looks at what the server sends them. */
        private void checkClientFollows(List<MovementContext> rollers) {
            if (curve().getMaterial() == TrackMaterial.ANDESITE || rollers.isEmpty() || rollers.getFirst().position == null)
                return;
            TrackBlockEntity client = new TrackBlockEntity(level.getBlockEntity(a).getType(), a, level.getBlockState(a));
            client.loadWithComponents(level.getBlockEntity(a).getUpdateTag(level.registryAccess()), level.registryAccess());
            PartialConversion shown = PartiallyConverted.of(client.getConnections().get(b)).ccslopes$getConversion();
            Vec3 roller = rollers.getFirst().position;
            double passed = IntStream.rangeClosed(0, 200).mapToObj(i -> i / 200d)
                    .min(Comparator.comparingDouble(t -> curve().getPosition(t).distanceToSqr(roller))).orElseThrow();
            for (int g = 0; g < groups && (g + 1d) / groups < passed - 4 / curve().getLength(); g++)
                h.assertTrue(shown != null && shown.isConverted(curve().isPrimary() ? g : groups - 1 - g),
                        "roller passed " + passed + " of the curve, but players do not see group " + g + ": " + shown);
        }

        boolean arrived() {
            return !rollers().isEmpty() && rollers().getFirst().position != null
                    && (turnsEast ? rollers().getFirst().position.x > b.getX() + 3 : rollers().getFirst().position.z > b.getZ() + 3);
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
        drive(h, new Run(h, items, primaryAtStart), speed, primaryAtStart, rollers, run -> {});
    }

    /**
     * Drives once over the line and checks the track and the tracks used and returned.
     *
     * @param atEnd more checks before the train is removed
     */
    private static void drive(GameTestHelper h, Run run, double speed, boolean primaryAtStart, int rollers,
            Consumer<Run> atEnd) {
        int[] partial = { 0 };
        boolean[] done = { false };
        if (run.alreadyConverted > 0)
            // one more if the first segment is a group of its own
            run.alreadyConverted = TrackConversion.convertSegments(run.level, run.a, run.b, TrackMaterial.ANDESITE,
                    IntStream.range(0, run.alreadyConverted * 2).toArray(), TrackConversion.Payment.FREE);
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
            int converted = Math.min(run.items - straight + run.alreadyConverted, run.groups);
            int used = converted - run.alreadyConverted + straight;
            h.assertFalse(run.train.derailed, "train derailed");
            h.assertTrue(run.train.graph != null, "train lost its track");
            if (CCSConfig.piecewiseTrackReplace())
                h.assertTrue(partial[0] > 0, "the curve never was in progress");
            // whole curves are paid in full, but then the part that already was new comes back
            h.assertValueEqual(run.items - run.stored(TrackMaterial.ANDESITE) - run.dropped(TrackMaterial.ANDESITE), used,
                    "tracks used of " + run.groups + " and " + straight);
            h.assertValueEqual(run.stored(oldTrack()) + run.dropped(oldTrack()), CCSConfig.returnReplacedTracks() ? used : 0,
                    "old tracks returned");
            if (converted == run.groups) {
                h.assertTrue(run.state() == null, "gaps left: " + run.state());
                h.assertValueEqual(run.curve().getMaterial(), TrackMaterial.ANDESITE, "material");
            } else {
                h.assertValueEqual(run.curve().getMaterial(), oldTrack(), "material");
                for (int i = 0; i < run.groups; i++)
                    h.assertValueEqual(run.state().isConverted(primaryAtStart ? i : run.groups - 1 - i), i < converted,
                            "group " + i + " from the start of the train's way");
            }
            // no gaps between the first and the last block replaced
            List<BlockPos> onWay = run.line.stream().dropWhile(pos -> !run.isNew(pos)).toList();
            h.assertTrue(converted < run.groups || onWay.stream().limit(straight).allMatch(run::isNew), "gaps in straight track");
            if (CCSConfig.smoothTrackReplace())
                run.checkEdgeMaterials();
            atEnd.accept(run);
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

    /** Everything goes into the barrel as long as there is room. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void replacedTracksAreStored(GameTestHelper h) {
        drive(h, new Run(h, 64, true), 0.4, true, 1,
                run -> h.assertValueEqual(run.dropped(oldTrack()), 0, "dropped tracks"));
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void replacedTracksAreDroppedIfFull(GameTestHelper h) {
        Run full = new Run(h, 64, true);
        full.full = true;
        drive(h, full, 0.4, true, 1, run -> h.assertValueEqual(run.stored(oldTrack()), 0, "stored tracks"));
    }

    /** The new track is taken out first, so the old one finds the slot of the last new one empty. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void lastTrackMakesRoom(GameTestHelper h) {
        Run full = new Run(h, 4, true);
        full.full = true;
        drive(h, full, 0.4, true, 1, run -> h.assertValueEqual(run.stored(oldTrack()), 1, "stored tracks"));
    }

    /** The part that was new before is neither paid nor returned. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void partlyConvertedCurveIsFinished(GameTestHelper h) {
        Run started = new Run(h, 64, false);
        started.alreadyConverted = 3;
        drive(h, started, 0.4, false, 1, run -> {});
    }

    private static final String NO_RETURN = "ccslopes_no_return", WHOLE_CURVES = "ccslopes_whole_curves";

    @BeforeBatch(batch = NO_RETURN)
    public static void switchOffReturn(ServerLevel level) {
        CCSConfig.RETURN_REPLACED_TRACKS.set(false);
    }

    @AfterBatch(batch = NO_RETURN)
    public static void switchOnReturn(ServerLevel level) {
        CCSConfig.RETURN_REPLACED_TRACKS.set(true);
    }

    @GameTest(template = "empty", timeoutTicks = 400, batch = NO_RETURN)
    public static void replacedTracksVanishIfSwitchedOff(GameTestHelper h) {
        drive(h, 0.4, 64, true, 1);
    }

    @BeforeBatch(batch = WHOLE_CURVES)
    public static void switchOffPiecewise(ServerLevel level) {
        CCSConfig.PIECEWISE_TRACK_REPLACE.set(false);
    }

    @AfterBatch(batch = WHOLE_CURVES)
    public static void switchOnPiecewise(ServerLevel level) {
        CCSConfig.PIECEWISE_TRACK_REPLACE.set(true);
    }

    @GameTest(template = "empty", timeoutTicks = 400, batch = WHOLE_CURVES)
    public static void wholeCurveIsReturnedOnce(GameTestHelper h) {
        drive(h, 0.4, 64, true, 1);
    }

    @GameTest(template = "empty", timeoutTicks = 400, batch = WHOLE_CURVES)
    public static void wholeCurveReturnsBothMaterials(GameTestHelper h) {
        Run started = new Run(h, 64, false);
        started.alreadyConverted = 3;
        drive(h, started, 0.4, false, 1, run -> {});
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void diagonalTrackIsReplaced(GameTestHelper h) {
        drive(h, Run.diagonal(h, 64), 0.4, true, 1, run -> h.assertTrue(run.isNew(run.b.offset(2, 0, 2)), "diagonal track is old"));
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void crossingIsReplaced(GameTestHelper h) {
        Run crossing = new Run(h, 64, true);
        BlockPos middle = crossing.b.south(2);
        BlockState old = crossing.level.getBlockState(middle);
        crossing.level.setBlock(middle, old.setValue(TrackBlock.SHAPE, TrackShape.CR_O), 3);
        for (int x : new int[] { -2, -1, 1, 2 })
            crossing.level.setBlock(middle.east(x), old.setValue(TrackBlock.SHAPE, TrackShape.XO), 3);
        drive(h, crossing, 0.4, true, 1, run -> {
            h.assertTrue(run.isNew(middle), "crossing is old");
            h.assertValueEqual(run.level.getBlockState(middle).getValue(TrackBlock.SHAPE), TrackShape.CR_O, "shape");
            h.assertFalse(run.isNew(middle.east()) || run.isNew(middle.west()), "the other line was replaced too");
        });
    }

    /** A train with a schedule drives through without ever losing its destination, past a signal to a station. */
    @GameTest(template = "empty", timeoutTicks = 1000)
    public static void scheduledTrainKeepsItsDestination(GameTestHelper h) {
        Run run = new Run(h, 64, true);
        BlockPos station = placeOnTrack(run, AllBlocks.TRACK_STATION.getDefaultState(), run.b.south(5));
        BlockPos signal = placeOnTrack(run, AllBlocks.TRACK_SIGNAL.getDefaultState(), run.b.south(1));
        String name = "ccslopes " + station.toShortString();
        TrackBlockEntity start = (TrackBlockEntity) run.level.getBlockEntity(run.a);
        boolean[] started = { false }, done = { false };
        h.onEachTick(() -> {
            if (done[0])
                return;
            GlobalStation point = ((StationBlockEntity) run.level.getBlockEntity(station)).getStation();
            if (run.train == null) {
                if (h.getTick() < 20 || !run.lineReady() || point == null
                        || ((SignalBlockEntity) run.level.getBlockEntity(signal)).getSignal() == null)
                    return;
                point.name = name;
                run.assemble(1);
                run.train.runtime.setSchedule(scheduleTo(name), false);
                return;
            }
            run.tick(0);
            boolean arrived = run.train.getCurrentStation() == point;
            boolean underway = run.train.navigation.destination == point;
            h.assertTrue(!started[0] || underway || arrived, "the train lost its destination");
            started[0] |= underway;
            if (!arrived || !started[0])
                return;
            done[0] = true;
            h.assertTrue(run.curve().getMaterial() == TrackMaterial.ANDESITE && run.isNew(run.a) && run.isNew(run.b), "not replaced");
            h.assertTrue(run.level.getBlockEntity(run.a) == start && start.getBlockState() == run.level.getBlockState(run.a),
                    "the block entity at the end of the curve was exchanged");
            run.checkEdgeMaterials();
            checkSaved(run);
            run.end();
        });
    }

    /** Like using the item on the track and then on the ground beside it. */
    private static BlockPos placeOnTrack(Run run, BlockState block, BlockPos track) {
        BlockPos pos = track.east(3);
        run.level.setBlock(pos, block, 3);
        BlockEntity be = run.level.getBlockEntity(pos);
        CompoundTag tag = be.saveWithFullMetadata(run.level.registryAccess());
        tag.put("TargetTrack", NbtUtils.writeBlockPos(track.subtract(pos)));
        tag.putBoolean("TargetDirection", false);
        be.loadWithComponents(tag, run.level.registryAccess());
        return pos;
    }

    private static Schedule scheduleTo(String station) {
        DestinationInstruction destination = new DestinationInstruction();
        destination.getData().putString("Text", station);
        ScheduleEntry entry = new ScheduleEntry();
        entry.instruction = destination;
        Schedule schedule = new Schedule();
        schedule.entries.add(entry);
        schedule.cyclic = false;
        return schedule;
    }

    /** Saves and loads the track graph and the end of the curve. */
    private static void checkSaved(Run run) {
        GameTestHelper h = run.h;
        var registries = run.level.registryAccess();
        DimensionPalette dimensions = new DimensionPalette();
        TrackGraph loaded = TrackGraph.read(run.graph.write(registries, dimensions), registries, dimensions);
        h.assertValueEqual(loaded.getNodes(), run.graph.getNodes(), "saved nodes");
        for (var location : loaded.getNodes())
            for (var next : loaded.getConnectionsFrom(loaded.locateNode(location)).entrySet()) {
                TrackEdge now = run.graph.getConnection(Couple.create(run.graph.locateNode(location),
                        run.graph.locateNode(next.getKey().getLocation())));
                h.assertValueEqual(next.getValue().getTrackMaterial(), now.getTrackMaterial(), "saved material");
            }
        BlockEntity end = BlockEntity.loadStatic(run.b, run.level.getBlockState(run.b),
                run.level.getBlockEntity(run.b).saveWithFullMetadata(registries), registries);
        h.assertValueEqual(((TrackBlockEntity) end).getConnections().get(run.a).getMaterial(), TrackMaterial.ANDESITE, "saved curve");
    }

    private static final String NOT_SMOOTH = "ccslopes_not_smooth";

    @BeforeBatch(batch = NOT_SMOOTH)
    public static void switchOffSmooth(ServerLevel level) {
        CCSConfig.SMOOTH_TRACK_REPLACE.set(false);
    }

    @AfterBatch(batch = NOT_SMOOTH)
    public static void switchOnSmooth(ServerLevel level) {
        CCSConfig.SMOOTH_TRACK_REPLACE.set(true);
    }

    /** Then straight track is up to Steam 'n' Rails. */
    @GameTest(template = "empty", timeoutTicks = 400, batch = NOT_SMOOTH)
    public static void straightTrackIsLeftToRailways(GameTestHelper h) {
        drive(h, new Run(h, 64, true), 0.4, true, 1,
                run -> h.assertValueEqual(run.isNew(run.a), RAILWAYS, "straight track replaced"));
    }

    private static final String LONG_TURN = "ccslopes_long_turn";

    /** In batches of their own, since they reach far beyond the space of a test. */
    @GameTest(template = "empty", timeoutTicks = 1000, batch = LONG_TURN)
    public static void longTurnAppearsBehindTheRoller(GameTestHelper h) {
        driveLongTurn(h, true);
    }

    @GameTest(template = "empty", timeoutTicks = 1000, batch = LONG_TURN + "_other_end")
    public static void longTurnFromTheOtherEndAppearsBehindTheRoller(GameTestHelper h) {
        driveLongTurn(h, false);
    }

    private static void driveLongTurn(GameTestHelper h, boolean primaryAtStart) {
        ChunkPos from = new ChunkPos(h.absolutePos(new BlockPos(-8, 0, -8))), to = new ChunkPos(h.absolutePos(new BlockPos(56, 0, 48)));
        ChunkPos.rangeClosed(from, to).forEach(chunk -> h.getLevel().setChunkForced(chunk.x, chunk.z, true));
        drive(h, Run.longTurn(h, 640, primaryAtStart), 0.4, primaryAtStart, 3,
                run -> ChunkPos.rangeClosed(from, to).forEach(chunk -> h.getLevel().setChunkForced(chunk.x, chunk.z, false)));
    }
}
