package com.minecraftcitiesnetwork.directions.drive;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The blocks of a world save, as vehicles meet them, read from its region files as they are asked for. Only the
 * sections between two heights are kept. What the save does not have is NaN, as an unloaded chunk is on a server.
 * Safe to use from several threads.
 */
final class WorldSave implements RoadBlocks {
    private static final int SECTOR = 4096;
    private static final int GZIP = 1;
    private static final int ZLIB = 2;
    private static final int NONE = 3;
    /** Heights are kept in sixteenths of a block. */
    private static final double UNIT = 16;

    /** The heights of one section's palette, and its entries packed as the save packs them. */
    private record Section(byte @NotNull [] heights, long @Nullable [] data, int bits) {
        double height(int x, int y, int z) {
            if (data == null) {
                return heights[0] / UNIT;
            }
            int i = y << 8 | z << 4 | x;
            int per = 64 / bits;
            int entry = (int) (data[i / per] >>> (i % per * bits) & ((1L << bits) - 1));
            return entry < heights.length ? heights[entry] / UNIT : Double.NaN;
        }
    }

    /** The sections kept, from the lowest, or none for a chunk the save does not have. */
    private record Chunk(Section @Nullable [] sections) {
    }

    private static final Chunk MISSING = new Chunk(null);
    /** What a palette entry calls its block: older saves, newer ones, and a lone name kept in a compound. */
    private static final List<String> NAMES = List.of("Name", "id", "name", "");

    private final Path region;
    private final int lowest;
    private final int highest;
    private final Map<Long, Chunk> chunks = new ConcurrentHashMap<>();
    private final Map<Long, FileChannel> files = new ConcurrentHashMap<>();
    private final List<String> problems = new ArrayList<>();

    /** @param lowest and {@code highest}, the blocks kept */
    WorldSave(@NotNull Path region, int lowest, int highest) {
        this.region = region;
        this.lowest = Math.floorDiv(lowest, 16);
        this.highest = Math.floorDiv(highest, 16);
    }

    @Override
    public double height(int x, int y, int z) {
        int section = Math.floorDiv(y, 16);
        if (section < lowest || section > highest) {
            return Double.NaN;
        }
        int cx = x >> 4;
        int cz = z >> 4;
        Chunk chunk = chunks.computeIfAbsent((long) cx << 32 | cz & 0xffffffffL, key -> read(cx, cz));
        if (chunk.sections() == null) {
            return Double.NaN;
        }
        Section s = chunk.sections()[section - lowest];
        return s == null ? 0 : s.height(x & 15, y & 15, z & 15);
    }

    /** What could not be read, one line each. */
    synchronized @NotNull List<String> problems() {
        return List.copyOf(problems);
    }

    private synchronized void problem(@NotNull String what) {
        problems.add(what);
    }

    private @NotNull Chunk read(int cx, int cz) {
        int rx = cx >> 5;
        int rz = cz >> 5;
        try {
            FileChannel file = files.computeIfAbsent((long) rx << 32 | rz & 0xffffffffL, key -> open(rx, rz));
            if (file == null) {
                return MISSING;
            }
            ByteBuffer location = ByteBuffer.allocate(4);
            file.read(location, 4L * ((cx & 31) + (cz & 31) * 32));
            int at = location.getInt(0);
            if (at == 0) {
                return MISSING;
            }
            ByteBuffer head = ByteBuffer.allocate(5);
            file.read(head, (long) (at >>> 8) * SECTOR);
            int length = head.getInt(0);
            int compression = head.get(4);
            if (length <= 1) {
                return MISSING;
            }
            ByteBuffer body = ByteBuffer.allocate(length - 1);
            file.read(body, (long) (at >>> 8) * SECTOR + 5);
            InputStream raw = new ByteArrayInputStream(body.array());
            InputStream in = switch (compression) {
                case GZIP -> new GZIPInputStream(raw);
                case ZLIB -> new InflaterInputStream(raw);
                case NONE -> raw;
                default -> null;
            };
            if (in == null) {
                problem("chunk " + cx + ", " + cz + " is compressed in a way this cannot read: " + compression);
                return MISSING;
            }
            return chunk(new DataInputStream(in));
        } catch (IOException | RuntimeException e) {
            problem("chunk " + cx + ", " + cz + ": " + e);
            return MISSING;
        }
    }

    private @Nullable FileChannel open(int rx, int rz) {
        Path file = region.resolve("r." + rx + "." + rz + ".mca");
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            return FileChannel.open(file, StandardOpenOption.READ);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private @NotNull Chunk chunk(@NotNull DataInputStream in) throws IOException {
        Object root = Nbt.read(in);
        Map<String, Object> level = (Map<String, Object>) root;
        if (level.get("Level") instanceof Map<?, ?> old) {
            level = (Map<String, Object>) old;
        }
        Section[] sections = new Section[highest - lowest + 1];
        if (!(level.get("sections") instanceof List<?> list)) {
            return new Chunk(sections);
        }
        for (Object each : list) {
            Map<String, Object> section = (Map<String, Object>) each;
            int y = ((Number) section.get("Y")).intValue();
            if (y < lowest || y > highest || !(section.get("block_states") instanceof Map<?, ?> states)) {
                continue;
            }
            List<Object> palette = (List<Object>) states.get("palette");
            byte[] heights = new byte[palette.size()];
            for (int i = 0; i < heights.length; i++) {
                heights[i] = (byte) Math.round(height(palette.get(i)) * UNIT);
            }
            long[] data = palette.size() > 1 ? (long[]) states.get("data") : null;
            int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(palette.size() - 1));
            sections[y - lowest] = new Section(heights, data, bits);
        }
        return new Chunk(sections);
    }

    /** An entry of a palette: a name alone for a block in its default state, or a name with properties. */
    @SuppressWarnings("unchecked")
    private static double height(@NotNull Object entry) {
        if (entry instanceof String name) {
            return BlockHeights.of(name, Map.of());
        }
        Map<String, Object> block = (Map<String, Object>) entry;
        Object name = NAMES.stream().filter(block::containsKey).findFirst().map(block::get).orElse(null);
        if (!(name instanceof String)) {
            throw new IllegalStateException("a palette entry with " + describe(block));
        }
        Map<String, String> state = new HashMap<>();
        for (String key : new String[] {"Properties", "properties"}) {
            if (block.get(key) instanceof Map<?, ?> properties) {
                properties.forEach((k, v) -> state.put((String) k, String.valueOf(v)));
            }
        }
        return BlockHeights.of((String) name, state);
    }

    @SuppressWarnings("unchecked")
    private static @NotNull String describe(@NotNull Map<String, Object> block) {
        StringBuilder b = new StringBuilder();
        block.forEach((k, v) -> b.append(k).append('=').append(v instanceof Map<?, ?> m
                ? "{" + describe((Map<String, Object>) m) + "}" : v).append(' '));
        return b.toString();
    }

    /** Named binary tags, as far as a chunk needs: compounds become maps, lists lists, arrays arrays. */
    private static final class Nbt {
        private Nbt() {
        }

        static @Nullable Object read(@NotNull DataInputStream in) throws IOException {
            int type = in.readUnsignedByte();
            in.skipNBytes(in.readUnsignedShort());
            return value(in, type);
        }

        private static @Nullable Object value(@NotNull DataInputStream in, int type) throws IOException {
            return switch (type) {
                case 1 -> in.readByte();
                case 2 -> in.readShort();
                case 3 -> in.readInt();
                case 4 -> in.readLong();
                case 5 -> in.readFloat();
                case 6 -> in.readDouble();
                case 7 -> in.readNBytes(in.readInt());
                case 8 -> string(in);
                case 9 -> list(in);
                case 10 -> compound(in);
                case 11 -> {
                    int[] ints = new int[in.readInt()];
                    for (int i = 0; i < ints.length; i++) {
                        ints[i] = in.readInt();
                    }
                    yield ints;
                }
                case 12 -> {
                    long[] longs = new long[in.readInt()];
                    for (int i = 0; i < longs.length; i++) {
                        longs[i] = in.readLong();
                    }
                    yield longs;
                }
                default -> throw new IOException("unknown tag " + type);
            };
        }

        private static @NotNull String string(@NotNull DataInputStream in) throws IOException {
            return new String(in.readNBytes(in.readUnsignedShort()), StandardCharsets.UTF_8);
        }

        private static @NotNull List<Object> list(@NotNull DataInputStream in) throws IOException {
            int type = in.readUnsignedByte();
            int n = in.readInt();
            List<Object> list = new ArrayList<>(Math.max(0, n));
            for (int i = 0; i < n; i++) {
                list.add(value(in, type));
            }
            return list;
        }

        private static @NotNull Map<String, Object> compound(@NotNull DataInputStream in) throws IOException {
            Map<String, Object> map = new HashMap<>();
            for (int type = in.readUnsignedByte(); type != 0; type = in.readUnsignedByte()) {
                String name = string(in);
                map.put(name, value(in, type));
            }
            return map;
        }
    }
}
