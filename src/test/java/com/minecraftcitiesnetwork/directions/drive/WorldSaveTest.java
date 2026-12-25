package com.minecraftcitiesnetwork.directions.drive;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.DeflaterOutputStream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorldSaveTest {
    @TempDir
    Path region;

    /** Writes NBT by hand: a tag's type, its name, then its value. */
    private static final class Nbt {
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final DataOutputStream out = new DataOutputStream(bytes);

        Nbt name(int type, String name) throws IOException {
            out.writeByte(type);
            byte[] utf = name.getBytes(StandardCharsets.UTF_8);
            out.writeShort(utf.length);
            out.write(utf);
            return this;
        }

        Nbt string(String value) throws IOException {
            byte[] utf = value.getBytes(StandardCharsets.UTF_8);
            out.writeShort(utf.length);
            out.write(utf);
            return this;
        }
    }

    /**
     * One chunk at 0, 0: section 4 (y 64 to 79) has stone below y 65 and a bottom slab and a fence on it. The palette
     * names its blocks in each of the ways saves do.
     */
    private void writeRegion() throws IOException {
        Nbt n = new Nbt();
        n.name(10, "");
        n.name(3, "DataVersion").out.writeInt(5000);
        n.name(9, "sections").out.writeByte(10);
        n.out.writeInt(2);
        // Section 3, all air: a palette of one, with no data.
        n.name(1, "Y").out.writeByte(3);
        n.name(10, "block_states").name(9, "palette").out.writeByte(8);
        n.out.writeInt(1);
        n.string("minecraft:air");
        n.out.writeByte(0);
        n.out.writeByte(0);
        // Section 4: a palette of air, stone, a slab by name alone, and a fence, as compounds of their own kinds.
        n.name(1, "Y").out.writeByte(4);
        n.name(10, "block_states").name(9, "palette").out.writeByte(10);
        n.out.writeInt(4);
        n.name(8, "Name").string("minecraft:air").out.writeByte(0);
        n.name(8, "Name").string("minecraft:stone").out.writeByte(0);
        n.name(8, "").string("minecraft:stone_slab").out.writeByte(0);
        n.name(8, "id").string("minecraft:oak_fence").name(10, "properties").name(8, "north").string("true")
                .out.writeByte(0);
        n.out.writeByte(0);
        long[] data = new long[256];
        for (int i = 0; i < 4096; i++) {
            int x = i & 15;
            int y = i >> 8;
            int z = (i >> 4) & 15;
            int value = y == 0 ? 1 : y == 1 && x == 2 && z == 3 ? 2 : y == 1 && x == 5 && z == 3 ? 3 : 0;
            data[i / 16] |= (long) value << (4 * (i % 16));
        }
        n.name(12, "data").out.writeInt(data.length);
        for (long l : data) n.out.writeLong(l);
        n.out.writeByte(0);
        n.out.writeByte(0);
        n.out.writeByte(0);
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        try (DeflaterOutputStream z = new DeflaterOutputStream(packed)) {
            z.write(n.bytes.toByteArray());
        }
        byte[] chunk = packed.toByteArray();
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        DataOutputStream f = new DataOutputStream(file);
        int sectors = (chunk.length + 5 + 4095) / 4096;
        f.writeInt(2 << 8 | sectors);
        f.write(new byte[8192 - 4]);
        f.writeInt(chunk.length + 1);
        f.writeByte(2);
        f.write(chunk);
        f.write(new byte[sectors * 4096 - chunk.length - 5]);
        Files.write(region.resolve("r.0.0.mca"), file.toByteArray());
    }

    @Test
    void itReadsBlocksFromARegionFile() throws IOException {
        writeRegion();
        WorldSave save = new WorldSave(region, 48, 95);
        Assertions.assertEquals(1, save.height(7, 64, 7));
        Assertions.assertEquals(0.5, save.height(2, 65, 3));
        Assertions.assertEquals(1.5, save.height(5, 65, 3));
        Assertions.assertEquals(0, save.height(6, 65, 3));
        Assertions.assertEquals(0, save.height(6, 50, 3));
    }

    @Test
    void whatIsNotSavedIsUnknown() throws IOException {
        writeRegion();
        WorldSave save = new WorldSave(region, 48, 95);
        Assertions.assertTrue(Double.isNaN(save.height(40, 64, 7)));
        Assertions.assertTrue(Double.isNaN(save.height(600, 64, 7)));
        Assertions.assertTrue(Double.isNaN(save.height(7, 200, 7)));
        Assertions.assertEquals(List.of(), save.problems());
    }
}
