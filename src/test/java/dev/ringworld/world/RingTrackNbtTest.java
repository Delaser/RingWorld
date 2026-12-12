package dev.ringworld.world;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.ringworld.world.RingTrackNbt.ByteArrayValue;
import dev.ringworld.world.RingTrackNbt.ByteValue;
import dev.ringworld.world.RingTrackNbt.CompoundValue;
import dev.ringworld.world.RingTrackNbt.DoubleValue;
import dev.ringworld.world.RingTrackNbt.FloatValue;
import dev.ringworld.world.RingTrackNbt.IntArrayValue;
import dev.ringworld.world.RingTrackNbt.IntValue;
import dev.ringworld.world.RingTrackNbt.ListValue;
import dev.ringworld.world.RingTrackNbt.LongArrayValue;
import dev.ringworld.world.RingTrackNbt.LongValue;
import dev.ringworld.world.RingTrackNbt.ShortValue;
import dev.ringworld.world.RingTrackNbt.StringValue;
import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RingTrackNbtTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void allBinaryNbtTypesRoundTripWithoutMinecraftClasses() throws IOException {
        LinkedHashMap<String, RingTrackNbt.Value> values = new LinkedHashMap<>();
        values.put("byte", new ByteValue((byte) -7));
        values.put("short", new ShortValue((short) 32_000));
        values.put("int", new IntValue(-123_456));
        values.put("long", new LongValue(9_000_000_000L));
        values.put("float", new FloatValue(1.25f));
        values.put("double", new DoubleValue(-9.5));
        values.put("bytes", new ByteArrayValue(new byte[] {1, -2, 3}));
        values.put("string", new StringValue("ring\u0000world"));
        values.put("list", new ListValue((byte) 3, List.of(new IntValue(1), new IntValue(2))));
        values.put("compound", new CompoundValue(Map.of("nested", new LongValue(4))));
        values.put("ints", new IntArrayValue(new int[] {1, -2, 3}));
        values.put("longs", new LongArrayValue(new long[] {Long.MIN_VALUE, Long.MAX_VALUE}));
        CompoundValue root = new CompoundValue(values);

        byte[] first = RingTrackNbt.write(root);
        CompoundValue decoded = RingTrackNbt.read(first);
        byte[] second = RingTrackNbt.write(decoded);

        assertEquals(root, decoded);
        assertArrayEquals(first, second);
    }

    @Test
    void arraysCollectionsAndWithOperationsAreImmutable() {
        int[] source = {1, 2, 3};
        IntArrayValue array = new IntArrayValue(source);
        source[0] = 9;
        int[] returned = array.value();
        returned[1] = 9;
        assertArrayEquals(new int[] {1, 2, 3}, array.value());

        LinkedHashMap<String, RingTrackNbt.Value> sourceMap = new LinkedHashMap<>();
        sourceMap.put("a", new IntValue(1));
        CompoundValue compound = new CompoundValue(sourceMap);
        sourceMap.put("b", new IntValue(2));
        CompoundValue changed = compound.with("b", new IntValue(2));
        assertEquals(List.of("a"), List.copyOf(compound.values().keySet()));
        assertEquals(List.of("a", "b"), List.copyOf(changed.values().keySet()));
        assertNotSame(compound, changed);
        assertThrows(UnsupportedOperationException.class,
                () -> compound.values().put("x", new IntValue(3)));
    }

    @Test
    void compressedSavedDataRoundTripsThroughADisposableFile() throws IOException {
        CompoundValue root = new CompoundValue(Map.of(
                "data", new CompoundValue(Map.of("value", new IntValue(42)))));
        Path saved = temporaryDirectory.resolve("create_tracks.dat");
        RingTrackNbt.writeCompressed(root, saved);
        assertEquals(root, RingTrackNbt.readCompressed(saved));
    }

    @Test
    void malformedBinaryInputFailsClosed() {
        assertThrows(IOException.class,
                () -> RingTrackNbt.read(new byte[] {3, 0, 0, 0, 0, 0}));
        byte[] nonemptyEndList = {10, 0, 0, 9, 0, 1, 'x', 0, 0, 0, 0, 1, 0};
        assertThrows(IOException.class,
                () -> RingTrackNbt.read(new ByteArrayInputStream(nonemptyEndList)));
        assertThrows(IllegalArgumentException.class,
                () -> new ListValue((byte) 3, List.of(new LongValue(1))));
    }

    @Test
    void trailingDecompressedBytesAreRejectedForRawAndCompressedEvidence() throws IOException {
        CompoundValue root = new CompoundValue(Map.of("value", new IntValue(42)));
        byte[] encoded = RingTrackNbt.write(root);
        byte[] trailing = Arrays.copyOf(encoded, encoded.length + 3);
        trailing[encoded.length] = 1;
        trailing[encoded.length + 1] = 2;
        trailing[encoded.length + 2] = 3;
        assertThrows(IOException.class, () -> RingTrackNbt.read(trailing));

        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(compressed)) {
            gzip.write(trailing);
        }
        Path path = temporaryDirectory.resolve("trailing-create_tracks.dat");
        Files.write(path, compressed.toByteArray());
        assertThrows(IOException.class, () -> RingTrackNbt.readCompressed(path));
    }
}
