package dev.ringworld.server;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingChunkLoadStateTest {
    private static CompoundTag record() {
        var tag = new CompoundTag();
        tag.putInt("DataVersion", 3465);
        tag.putInt("xPos", 127);
        tag.putInt("yPos", -4);
        tag.putInt("zPos", -2);
        tag.putString("Status", "minecraft:carvers");
        tag.put("sections", new ListTag());
        tag.put("structures", new CompoundTag());
        tag.put("Heightmaps", new CompoundTag());
        return tag;
    }

    private static boolean current(CompoundTag tag) {
        return RingChunkLoadState.current(tag, new ChunkPos(127, -2), -4, "minecraft:carvers", 3465);
    }

    @Test void existingAndExplicitSaveRequests() {
        var tag = record();
        assertTrue(current(tag));
        tag.putBoolean("shouldSave", true);
        assertFalse(current(tag));
    }

    @Test void upgradingOrIncompleteRecordsNeedSaving() {
        for (var key : new String[]{"UpgradeData", "below_zero_retrogen", "blending_data"}) {
            var tag = record();
            tag.put(key, new CompoundTag());
            assertFalse(current(tag));
        }
        for (var key : record().getAllKeys()) {
            var tag = record();
            tag.remove(key);
            assertFalse(current(tag), key);
        }
    }

    @Test void relocatedAndConvertedRecordsNeedSaving() {
        for (var key : new String[]{"xPos", "yPos", "zPos", "DataVersion"}) {
            var tag = record();
            tag.putInt(key, tag.getInt(key) + 1);
            assertFalse(current(tag), key);
        }
        var tag = record();
        tag.putString("Status", "minecraft:full");
        assertFalse(current(tag));
    }
}
