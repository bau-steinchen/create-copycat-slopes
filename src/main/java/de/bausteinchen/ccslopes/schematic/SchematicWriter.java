package de.bausteinchen.ccslopes.schematic;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Writes blocks into the vanilla structure template format (the same format Create's Schematic and Quill uses).
 * Air is never written, so the Schematicannon leaves everything else untouched.
 */
public final class SchematicWriter {
    public record Written(byte[] gzipped, BlockPos origin, Vec3i size) {}

    private SchematicWriter() {}

    public static Written write(List<BedBuilder.Placed> blocks) throws IOException {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BedBuilder.Placed p : blocks) {
            BlockPos b = p.pos();
            minX = Math.min(minX, b.getX()); minY = Math.min(minY, b.getY()); minZ = Math.min(minZ, b.getZ());
            maxX = Math.max(maxX, b.getX()); maxY = Math.max(maxY, b.getY()); maxZ = Math.max(maxZ, b.getZ());
        }
        BlockPos origin = new BlockPos(minX, minY, minZ);
        Vec3i size = new Vec3i(maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1);

        Map<BlockState, Integer> paletteIndex = new HashMap<>();
        ListTag palette = new ListTag();
        ListTag blockList = new ListTag();
        for (BedBuilder.Placed p : blocks) {
            Integer idx = paletteIndex.get(p.state());
            if (idx == null) {
                idx = palette.size();
                paletteIndex.put(p.state(), idx);
                palette.add(NbtUtils.writeBlockState(p.state()));
            }
            CompoundTag entry = new CompoundTag();
            BlockPos rel = p.pos().subtract(origin);
            entry.put("pos", intList(rel.getX(), rel.getY(), rel.getZ()));
            entry.putInt("state", idx);
            if (p.nbt() != null)
                entry.put("nbt", p.nbt().copy());
            blockList.add(entry);
        }

        CompoundTag root = new CompoundTag();
        root.put("size", intList(size.getX(), size.getY(), size.getZ()));
        root.put("palette", palette);
        root.put("blocks", blockList);
        root.put("entities", new ListTag());
        NbtUtils.addCurrentDataVersion(root);

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.writeCompressed(root, bytes);
        return new Written(bytes.toByteArray(), origin, size);
    }

    private static ListTag intList(int... values) {
        ListTag l = new ListTag();
        for (int v : values) l.add(IntTag.valueOf(v));
        return l;
    }
}
