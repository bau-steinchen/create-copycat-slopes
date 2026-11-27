package de.bausteinchen.ccslopes.schematic;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.schematics.SchematicItem;
import com.simibubi.create.foundation.utility.CreatePaths;

import de.bausteinchen.ccslopes.CCSConfig;
import de.bausteinchen.ccslopes.item.PlannerSettings;
import de.bausteinchen.ccslopes.network.CCSNetwork;
import de.bausteinchen.ccslopes.track.TrackTarget;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Server side export: recompute the bed, write {@code schematics/uploaded/<player>/<name>.nbt} (where Create's
 * Schematicannon looks for it) and hand out a schematic item that is already deployed at the right spot.
 */
public final class SchematicExporter {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Larger schematics are not mirrored to the client folder (custom payload limit). */
    public static final int MAX_SYNC_BYTES = 900_000;

    private SchematicExporter() {}

    /** Export failure with a message for the player. */
    public static final class ExportException extends Exception {
        public final Component message;
        ExportException(Component message) {
            super(message.getString());
            this.message = message;
        }
    }

    /** A written schematic file plus its deployed item. */
    public record Export(ItemStack item, String file, SchematicWriter.Written written, BedBuilder.Result result) {}

    public static void generate(ServerPlayer player, TrackTarget target, PlannerSettings settings, String name) {
        int reach = CCSConfig.maxReach();
        if (player.blockPosition().distSqr(target.pos()) > (double) reach * reach) {
            fail(player, Component.translatable("create_copycat_slopes.message.too_far", reach));
            return;
        }
        Export export;
        try {
            export = export(player.level(), player.getGameProfile().getName(), target, settings, name);
        } catch (ExportException e) {
            fail(player, e.message);
            return;
        }

        // The client keeps its own copy in schematics/ (needed for Create's in-world schematic preview and printing).
        byte[] bytes = export.written().gzipped();
        if (bytes.length <= MAX_SYNC_BYTES)
            PacketDistributor.sendToPlayer(player, new CCSNetwork.SchematicFile(export.file(), bytes));

        if (!player.getInventory().add(export.item()))
            player.drop(export.item(), false);
        player.closeContainer();
        BedBuilder.Result result = export.result();
        player.displayClientMessage(Component.translatable("create_copycat_slopes.message.created", export.file(),
                result.blocks().size(), result.copycatLayers(), result.copycatBlocks()).withStyle(ChatFormatting.GREEN), false);
    }

    /**
     * Recomputes the bed, writes {@code schematics/uploaded/<owner>/<name>.nbt} and returns a schematic item that is
     * already deployed with its anchor at the lower corner of the bed.
     */
    public static Export export(Level level, String owner, TrackTarget target, PlannerSettings rawSettings, String rawName)
            throws ExportException {
        PlannerSettings settings = rawSettings.clamped(CCSConfig.maxBedWidth());
        BedBuilder.Result result = BedBuilder.build(level, target, settings)
                .orElseThrow(() -> new ExportException(Component.translatable("create_copycat_slopes.message.no_track")));
        if (result.blocks().isEmpty())
            throw new ExportException(Component.translatable("create_copycat_slopes.message.empty"));
        if (result.blocks().size() > CCSConfig.maxBlocks())
            throw new ExportException(Component.translatable("create_copycat_slopes.message.too_big",
                    result.blocks().size(), CCSConfig.maxBlocks()));

        Path dir = CreatePaths.UPLOADED_SCHEMATICS_DIR.resolve(owner).normalize();
        if (!dir.startsWith(CreatePaths.UPLOADED_SCHEMATICS_DIR))
            throw new ExportException(Component.translatable("create_copycat_slopes.message.io_error"));

        SchematicWriter.Written written;
        String file;
        try {
            written = SchematicWriter.write(result.blocks());
            Files.createDirectories(dir);
            String base = sanitize(rawName.isBlank() ? target.defaultName() : rawName);
            file = base + ".nbt";
            for (int i = 2; Files.exists(dir.resolve(file)); i++)
                file = base + "_" + i + ".nbt";
            Files.write(dir.resolve(file), written.gzipped());
        } catch (IOException e) {
            LOGGER.error("Could not write schematic for {}", owner, e);
            throw new ExportException(Component.translatable("create_copycat_slopes.message.io_error"));
        }

        ItemStack schematic = SchematicItem.create(level, file, owner);
        schematic.set(AllDataComponents.SCHEMATIC_DEPLOYED, true);
        schematic.set(AllDataComponents.SCHEMATIC_ANCHOR, written.origin());
        schematic.set(AllDataComponents.SCHEMATIC_ROTATION, Rotation.NONE);
        schematic.set(AllDataComponents.SCHEMATIC_MIRROR, Mirror.NONE);
        schematic.set(AllDataComponents.SCHEMATIC_BOUNDS, written.size());
        return new Export(schematic, file, written, result);
    }

    private static void fail(ServerPlayer player, Component message) {
        player.displayClientMessage(message.copy().withStyle(ChatFormatting.RED), false);
    }

    /** Lower case letters, digits, '_', '-' and '.' only, at most 48 characters. */
    public static String sanitize(String name) {
        String s = name.trim().toLowerCase(Locale.ROOT).replace(' ', '_').replaceAll("[^a-z0-9_.-]", "");
        while (s.startsWith(".")) s = s.substring(1);
        if (s.endsWith(".nbt")) s = s.substring(0, s.length() - 4);
        if (s.length() > 48) s = s.substring(0, 48);
        return s.isEmpty() ? "slope" : s;
    }
}
