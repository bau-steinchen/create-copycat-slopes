package de.bausteinchen.ccslopes.network;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import de.bausteinchen.ccslopes.CCSRegistry;
import de.bausteinchen.ccslopes.CopycatSlopes;
import de.bausteinchen.ccslopes.clear.ObstacleClearer;
import de.bausteinchen.ccslopes.item.PlannerSettings;
import de.bausteinchen.ccslopes.item.TrackBedPlannerItem;
import de.bausteinchen.ccslopes.menu.PlannerMenu;
import de.bausteinchen.ccslopes.schematic.SchematicExporter;
import de.bausteinchen.ccslopes.track.TrackPaths;
import de.bausteinchen.ccslopes.track.TrackTarget;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class CCSNetwork {
    private CCSNetwork() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(CopycatSlopes.MOD_ID, path);
    }

    /** Client asks to open the planner menu for a track. */
    public record OpenPlanner(TrackTarget target) implements CustomPacketPayload {
        public static final Type<OpenPlanner> TYPE = new Type<>(id("open_planner"));
        public static final StreamCodec<ByteBuf, OpenPlanner> CODEC =
                TrackTarget.STREAM_CODEC.map(OpenPlanner::new, OpenPlanner::target);
        @Override public Type<OpenPlanner> type() { return TYPE; }
    }

    /** Client stores the menu settings on the held planner item. */
    public record SaveSettings(PlannerSettings settings) implements CustomPacketPayload {
        public static final Type<SaveSettings> TYPE = new Type<>(id("save_settings"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SaveSettings> CODEC =
                PlannerSettings.STREAM_CODEC.map(SaveSettings::new, SaveSettings::settings);
        @Override public Type<SaveSettings> type() { return TYPE; }
    }

    /** Client asks the server to build the schematic. */
    public record Generate(TrackTarget target, PlannerSettings settings, String name) implements CustomPacketPayload {
        public static final Type<Generate> TYPE = new Type<>(id("generate"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Generate> CODEC = StreamCodec.composite(
                TrackTarget.STREAM_CODEC, Generate::target,
                PlannerSettings.STREAM_CODEC, Generate::settings,
                ByteBufCodecs.stringUtf8(64), Generate::name,
                Generate::new);
        @Override public Type<Generate> type() { return TYPE; }
    }

    /** Client asks the server to remove the blocks standing between the planned bed and the rails. */
    public record ClearObstacles(TrackTarget target, PlannerSettings settings) implements CustomPacketPayload {
        public static final Type<ClearObstacles> TYPE = new Type<>(id("clear_obstacles"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ClearObstacles> CODEC = StreamCodec.composite(
                TrackTarget.STREAM_CODEC, ClearObstacles::target,
                PlannerSettings.STREAM_CODEC, ClearObstacles::settings,
                ClearObstacles::new);
        @Override public Type<ClearObstacles> type() { return TYPE; }
    }

    /** Server sends the finished schematic so the client has it in its local schematics folder. */
    public record SchematicFile(String file, byte[] data) implements CustomPacketPayload {
        public static final Type<SchematicFile> TYPE = new Type<>(id("schematic_file"));
        public static final StreamCodec<FriendlyByteBuf, SchematicFile> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(128), SchematicFile::file,
                ByteBufCodecs.byteArray(SchematicExporter.MAX_SYNC_BYTES), SchematicFile::data,
                SchematicFile::new);
        @Override public Type<SchematicFile> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToServer(OpenPlanner.TYPE, OpenPlanner.CODEC, CCSNetwork::onOpen);
        r.playToServer(SaveSettings.TYPE, SaveSettings.CODEC, CCSNetwork::onSave);
        r.playToServer(Generate.TYPE, Generate.CODEC, CCSNetwork::onGenerate);
        r.playToServer(ClearObstacles.TYPE, ClearObstacles.CODEC, CCSNetwork::onClearObstacles);
        r.playToClient(SchematicFile.TYPE, SchematicFile.CODEC, CCSNetwork::onSchematicFile);
    }

    private static void onOpen(OpenPlanner msg, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player))
            return;
        if (TrackBedPlannerItem.handHolding(player) == null)
            return;
        TrackTarget target = msg.target();
        if (player.blockPosition().distSqr(target.pos()) > 128 * 128)
            return;
        if (TrackPaths.resolve(player.level(), target).isEmpty()) {
            player.displayClientMessage(Component.translatable("create_copycat_slopes.message.no_track"), true);
            return;
        }
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> new PlannerMenu(id, inv, target),
                Component.translatable("create_copycat_slopes.gui.title")), buf -> TrackTarget.STREAM_CODEC.encode(buf, target));
    }

    private static void onSave(SaveSettings msg, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player))
            return;
        InteractionHand hand = TrackBedPlannerItem.handHolding(player);
        if (hand == null)
            return;
        ItemStack stack = player.getItemInHand(hand);
        stack.set(CCSRegistry.PLANNER_SETTINGS.get(), msg.settings().clamped(9));
    }

    private static void onGenerate(Generate msg, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player)
            SchematicExporter.generate(player, msg.target(), msg.settings(), msg.name());
    }

    private static void onClearObstacles(ClearObstacles msg, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player && TrackBedPlannerItem.handHolding(player) != null)
            ObstacleClearer.clear(player, msg.target(), msg.settings());
    }

    private static void onSchematicFile(SchematicFile msg, IPayloadContext ctx) {
        String file = SchematicExporter.sanitize(msg.file().replace(".nbt", "")) + ".nbt";
        Path dir = FMLPaths.GAMEDIR.get().resolve("schematics");
        try {
            Files.createDirectories(dir);
            Path target = dir.resolve(file).normalize();
            if (target.startsWith(dir))
                Files.write(target, msg.data());
        } catch (IOException e) {
            CopycatSlopesLog.LOGGER.warn("Could not store schematic copy {}", file, e);
        }
    }

    /** Tiny holder so the network class does not need its own logger field in a record-heavy file. */
    static final class CopycatSlopesLog {
        static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    }
}
