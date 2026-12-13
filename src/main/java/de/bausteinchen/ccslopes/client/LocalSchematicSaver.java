package de.bausteinchen.ccslopes.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.simibubi.create.foundation.utility.CreatePaths;

import de.bausteinchen.ccslopes.schematic.BedBuilder;
import de.bausteinchen.ccslopes.schematic.SchematicExporter;
import de.bausteinchen.ccslopes.schematic.SchematicWriter;
import net.minecraft.core.BlockPos;

/**
 * Client only: writes the previewed bed into the player's own {@code schematics/} folder, without asking the server.
 * That folder is what Create's Schematic Table lists, and other mods that build schematics (e.g. Create: Buzzy Bees)
 * read it as well. An existing file with the same name is overwritten.
 */
public final class LocalSchematicSaver {
    private LocalSchematicSaver() {}

    /** A saved file and the lower corner of the bed in the world, so the player can place it exactly. */
    public record Saved(String file, BlockPos origin, int blocks) {}

    /** File name (with .nbt) the bed would be saved as. */
    public static String fileName(String rawName, String fallback) {
        return SchematicExporter.sanitize(rawName.isBlank() ? fallback : rawName) + ".nbt";
    }

    public static Path folder() {
        return CreatePaths.SCHEMATICS_DIR;
    }

    /** True if saving under this name would overwrite a file. */
    public static boolean exists(String file) {
        return Files.exists(folder().resolve(file));
    }

    public static Saved save(List<BedBuilder.Placed> blocks, String file) throws IOException {
        Path dir = folder();
        Path target = dir.resolve(file).normalize();
        if (!target.startsWith(dir))
            throw new IOException("Invalid schematic name " + file);
        SchematicWriter.Written written = SchematicWriter.write(blocks);
        Files.createDirectories(dir);
        Files.write(target, written.gzipped());
        return new Saved(file, written.origin(), blocks.size());
    }
}
