package dev.ringworld.world;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInput;
import java.io.DataInputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Small immutable NBT model used by compatibility migration analysis.
 *
 * <p>This deliberately has no Minecraft or third-party-mod dependency. It can
 * inspect an exact saved-data artifact before any loader or Create class is
 * initialized, and every rewrite produces a new tree rather than mutating the
 * source supplied to the analyzer.</p>
 */
public final class RingTrackNbt {
    private static final int MAX_DEPTH = 64;
    private static final int MAX_COLLECTION_LENGTH = 1_000_000;

    private RingTrackNbt() {}

    public sealed interface Value permits ByteValue, ShortValue, IntValue, LongValue,
            FloatValue, DoubleValue, ByteArrayValue, StringValue, ListValue,
            CompoundValue, IntArrayValue, LongArrayValue {
        byte type();
    }

    public record ByteValue(byte value) implements Value {
        @Override public byte type() { return 1; }
    }

    public record ShortValue(short value) implements Value {
        @Override public byte type() { return 2; }
    }

    public record IntValue(int value) implements Value {
        @Override public byte type() { return 3; }
    }

    public record LongValue(long value) implements Value {
        @Override public byte type() { return 4; }
    }

    public record FloatValue(float value) implements Value {
        @Override public byte type() { return 5; }
    }

    public record DoubleValue(double value) implements Value {
        @Override public byte type() { return 6; }
    }

    public record ByteArrayValue(byte[] value) implements Value {
        public ByteArrayValue { value = value.clone(); }
        @Override public byte[] value() { return value.clone(); }
        @Override public byte type() { return 7; }
        @Override public boolean equals(Object other) {
            return other instanceof ByteArrayValue array && Arrays.equals(value, array.value);
        }
        @Override public int hashCode() { return Arrays.hashCode(value); }
    }

    public record StringValue(String value) implements Value {
        public StringValue { Objects.requireNonNull(value, "value"); }
        @Override public byte type() { return 8; }
    }

    public record ListValue(byte elementType, List<Value> values) implements Value {
        public ListValue {
            values = List.copyOf(values);
            if (!(values.isEmpty() && elementType == 0) && (elementType < 1 || elementType > 12))
                throw new IllegalArgumentException("invalid NBT list element type: " + elementType);
            for (Value value : values) {
                if (value.type() != elementType)
                    throw new IllegalArgumentException("heterogeneous NBT list");
            }
        }
        public static ListValue empty(byte elementType) { return new ListValue(elementType, List.of()); }
        @Override public byte type() { return 9; }
    }

    public record CompoundValue(Map<String, Value> values) implements Value {
        public CompoundValue {
            Objects.requireNonNull(values, "values");
            LinkedHashMap<String, Value> copy = new LinkedHashMap<>();
            values.forEach((key, value) -> copy.put(
                    Objects.requireNonNull(key, "key"), Objects.requireNonNull(value, "value")));
            values = Collections.unmodifiableMap(copy);
        }
        public static CompoundValue of(Map<String, Value> values) { return new CompoundValue(values); }
        public Value get(String key) { return values.get(key); }
        public CompoundValue with(String key, Value value) {
            LinkedHashMap<String, Value> copy = new LinkedHashMap<>(values);
            copy.put(key, value);
            return new CompoundValue(copy);
        }
        public CompoundValue without(String key) {
            if (!values.containsKey(key)) return this;
            LinkedHashMap<String, Value> copy = new LinkedHashMap<>(values);
            copy.remove(key);
            return new CompoundValue(copy);
        }
        @Override public byte type() { return 10; }
    }

    public record IntArrayValue(int[] value) implements Value {
        public IntArrayValue { value = value.clone(); }
        @Override public int[] value() { return value.clone(); }
        @Override public byte type() { return 11; }
        @Override public boolean equals(Object other) {
            return other instanceof IntArrayValue array && Arrays.equals(value, array.value);
        }
        @Override public int hashCode() { return Arrays.hashCode(value); }
    }

    public record LongArrayValue(long[] value) implements Value {
        public LongArrayValue { value = value.clone(); }
        @Override public long[] value() { return value.clone(); }
        @Override public byte type() { return 12; }
        @Override public boolean equals(Object other) {
            return other instanceof LongArrayValue array && Arrays.equals(value, array.value);
        }
        @Override public int hashCode() { return Arrays.hashCode(value); }
    }

    public static CompoundValue readCompressed(Path path) throws IOException {
        try (InputStream input = new GZIPInputStream(Files.newInputStream(path))) {
            return read(input);
        }
    }

    public static CompoundValue read(byte[] bytes) throws IOException {
        return read(new ByteArrayInputStream(bytes));
    }

    public static CompoundValue read(InputStream input) throws IOException {
        DataInputStream data = new DataInputStream(input);
        byte type = data.readByte();
        if (type != 10) throw new IOException("NBT root must be a compound, found " + type);
        data.readUTF();
        CompoundValue root = (CompoundValue) readPayload(data, type, 0);
        if (data.read() != -1) throw new IOException("trailing bytes after NBT root");
        return root;
    }

    public static byte[] write(CompoundValue root) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        write(root, bytes);
        return bytes.toByteArray();
    }

    public static void write(CompoundValue root, OutputStream output) throws IOException {
        DataOutputStream data = new DataOutputStream(output);
        data.writeByte(10);
        data.writeUTF("");
        writePayload(data, root, 0);
        data.flush();
    }

    public static void writeCompressed(CompoundValue root, Path path) throws IOException {
        try (OutputStream output = new GZIPOutputStream(Files.newOutputStream(path))) {
            write(root, output);
        }
    }

    private static Value readPayload(DataInput input, byte type, int depth) throws IOException {
        requireDepth(depth);
        return switch (type) {
            case 1 -> new ByteValue(input.readByte());
            case 2 -> new ShortValue(input.readShort());
            case 3 -> new IntValue(input.readInt());
            case 4 -> new LongValue(input.readLong());
            case 5 -> new FloatValue(input.readFloat());
            case 6 -> new DoubleValue(input.readDouble());
            case 7 -> new ByteArrayValue(readByteArray(input));
            case 8 -> new StringValue(input.readUTF());
            case 9 -> readList(input, depth + 1);
            case 10 -> readCompound(input, depth + 1);
            case 11 -> new IntArrayValue(readIntArray(input));
            case 12 -> new LongArrayValue(readLongArray(input));
            default -> throw new IOException("unsupported NBT type: " + type);
        };
    }

    private static ListValue readList(DataInput input, int depth) throws IOException {
        byte type = input.readByte();
        int size = checkedLength(input.readInt());
        if (size != 0 && type == 0) throw new IOException("nonempty NBT list has TAG_End type");
        List<Value> values = new ArrayList<>(size);
        for (int index = 0; index < size; index++) values.add(readPayload(input, type, depth));
        return new ListValue(type, values);
    }

    private static CompoundValue readCompound(DataInput input, int depth) throws IOException {
        LinkedHashMap<String, Value> values = new LinkedHashMap<>();
        while (true) {
            byte type = input.readByte();
            if (type == 0) return new CompoundValue(values);
            String key = input.readUTF();
            if (values.put(key, readPayload(input, type, depth)) != null)
                throw new IOException("duplicate NBT compound key: " + key);
            if (values.size() > MAX_COLLECTION_LENGTH)
                throw new IOException("NBT compound is too large");
        }
    }

    private static byte[] readByteArray(DataInput input) throws IOException {
        byte[] values = new byte[checkedLength(input.readInt())];
        input.readFully(values);
        return values;
    }

    private static int[] readIntArray(DataInput input) throws IOException {
        int[] values = new int[checkedLength(input.readInt())];
        for (int index = 0; index < values.length; index++) values[index] = input.readInt();
        return values;
    }

    private static long[] readLongArray(DataInput input) throws IOException {
        long[] values = new long[checkedLength(input.readInt())];
        for (int index = 0; index < values.length; index++) values[index] = input.readLong();
        return values;
    }

    private static void writePayload(DataOutput output, Value value, int depth) throws IOException {
        requireDepth(depth);
            if (value instanceof ByteValue scalar) output.writeByte(scalar.value());
            else if (value instanceof ShortValue scalar) output.writeShort(scalar.value());
            else if (value instanceof IntValue scalar) output.writeInt(scalar.value());
            else if (value instanceof LongValue scalar) output.writeLong(scalar.value());
            else if (value instanceof FloatValue scalar) output.writeFloat(scalar.value());
            else if (value instanceof DoubleValue scalar) output.writeDouble(scalar.value());
            else if (value instanceof ByteArrayValue array) {
                byte[] values = array.value();
                output.writeInt(values.length);
                output.write(values);
            }
            else if (value instanceof StringValue string) output.writeUTF(string.value());
            else if (value instanceof ListValue list) {
                output.writeByte(list.elementType());
                output.writeInt(list.values().size());
                for (Value child : list.values()) writePayload(output, child, depth + 1);
            }
            else if (value instanceof CompoundValue compound) {
                for (Map.Entry<String, Value> entry : compound.values().entrySet()) {
                    output.writeByte(entry.getValue().type());
                    output.writeUTF(entry.getKey());
                    writePayload(output, entry.getValue(), depth + 1);
                }
                output.writeByte(0);
            }
            else if (value instanceof IntArrayValue array) {
                int[] values = array.value();
                output.writeInt(values.length);
                for (int item : values) output.writeInt(item);
            }
            else if (value instanceof LongArrayValue array) {
                long[] values = array.value();
                output.writeInt(values.length);
                for (long item : values) output.writeLong(item);
            } else throw new IllegalArgumentException("Invalid NBT value");
    }

    private static int checkedLength(int size) throws IOException {
        if (size < 0 || size > MAX_COLLECTION_LENGTH)
            throw new IOException("invalid NBT collection length: " + size);
        return size;
    }

    private static void requireDepth(int depth) throws IOException {
        if (depth > MAX_DEPTH) throw new IOException("NBT nesting exceeds " + MAX_DEPTH);
    }
}
