package dev.ringworld.server;

import dev.ringworld.world.RingUltraCoverage;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.ChunkPos;

import java.util.function.IntUnaryOperator;

/** Read-only, detached projection of saved surfaces. Decode the stable palette names
 * and padded height/section arrays only. Never run upgrades or instantiate a world,
 * block entity or chunk. Unknown layouts fall back to ordinary Atlas coverage. */
record RingUltraStorage(int minimum, int height) {
    int[] read(ChunkPos pos, CompoundTag tag) {
        int version = tag.getIntOr("DataVersion", -1);
        if (version < 0 || version > SharedConstants.getCurrentVersion().dataVersion().version()
                || tag.getIntOr("xPos", Integer.MIN_VALUE) != pos.x()
                || tag.getIntOr("zPos", Integer.MIN_VALUE) != pos.z()
                || tag.getIntOr("yPos", Integer.MIN_VALUE) != (minimum >> 4)
                || !"minecraft:full".equals(tag.getStringOr("status", ""))) return null;
        long[] values = tag.getCompoundOrEmpty("Heightmaps").getLongArray("WORLD_SURFACE").orElse(null);
        int bits = Integer.SIZE - Integer.numberOfLeadingZeros(height);
        if (values == null || values.length != Math.ceilDiv(256, 64 / bits)) return null;
        var columns = new Columns(minimum, height);
        for (var entry : tag.getListOrEmpty("sections")) {
            if (!(entry instanceof CompoundTag section)) continue;
            int y = section.getIntOr("Y", Integer.MIN_VALUE) - (minimum >> 4);
            if (y >= 0 && y < columns.states.length) columns.states[y] = section;
        }
        int[] cover = new int[256];
        for (int i = 0; i < 256; i++) {
            int top = minimum - 1 + unpack(values, bits, i);
            if (top < minimum || top >= minimum + height) continue;
            columns.index = i;
            cover[i] = RingUltraCoverage.scan(top, minimum, columns);
        }
        return cover;
    }

    private static int unpack(long[] cells, int bits, int index) {
        int perWord = 64 / bits;
        return (int)(cells[index / perWord] >>> (bits * (index % perWord))) & ((1 << bits) - 1);
    }

    private static int kind(Tag block) {
        String id = block instanceof CompoundTag compound
                ? compound.getStringOr("", compound.getStringOr("Name", compound.getStringOr("id", "")))
                : block.asString().orElse("");
        int split = id.indexOf(':');
        return split < 0 ? RingUltraSampler.type("minecraft", id)
                : RingUltraSampler.type(id.substring(0, split), id.substring(split + 1));
    }

    private record Section(int[] palette, int bits, long[] data) {
        static final Section UNKNOWN = new Section(new int[]{RingUltraCoverage.SOLID}, 0, null);

        static Section decode(CompoundTag section) {
            if (section == null) return UNKNOWN;
            var blocks = section.getCompoundOrEmpty("block_states");
            var list = blocks.getListOrEmpty("palette");
            if (list.isEmpty() || list.size() > 4096) return UNKNOWN;
            int[] types = new int[list.size()];
            for (int i = 0; i < types.length; i++) types[i] = kind(list.get(i));
            if (types.length == 1) return new Section(types, 0, null);
            int bits = Math.max(4, Integer.SIZE - Integer.numberOfLeadingZeros(types.length - 1));
            long[] data = blocks.getLongArray("data").orElse(null);
            if (data == null || data.length != Math.ceilDiv(4096, 64 / bits)) return UNKNOWN;
            return new Section(types, bits, data);
        }

        int at(int index) {
            int id = bits == 0 ? 0 : unpack(data, bits, index);
            return id < palette.length ? palette[id] : RingUltraCoverage.SOLID;
        }
    }

    private static final class Columns implements IntUnaryOperator {
        final CompoundTag[] states;
        final Section[] decoded;
        final int min;
        int index;
        Columns(int min, int height) {
            this.min = min;
            states = new CompoundTag[height >> 4];
            decoded = new Section[states.length];
        }
        @Override public int applyAsInt(int y) {
            int slot = (y - min) >> 4;
            if (decoded[slot] == null) decoded[slot] = Section.decode(states[slot]);
            return decoded[slot].at(((y & 15) << 8) | index);
        }
    }
}
