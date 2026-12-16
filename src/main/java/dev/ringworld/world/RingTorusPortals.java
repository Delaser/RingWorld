package dev.ringworld.world;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Last used exit for each portal frame. Each dimension owns its own keys. */
public final class RingTorusPortals extends SavedData {
    private final Map<String, BlockPos> links = new HashMap<>();

    private static RingTorusPortals read(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        RingTorusPortals portals = new RingTorusPortals();
        CompoundTag entries = tag.getCompound("Links");
        for (String key : entries.getAllKeys()) {
            if (entries.contains(key, 4)) portals.links.put(key, BlockPos.of(entries.getLong(key)));
        }
        return portals;
    }

    @Override public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        CompoundTag entries = new CompoundTag();
        links.forEach((key, pos) -> entries.putLong(key, pos.asLong()));
        tag.put("Links", entries);
        return tag;
    }

    public static RingTorusPortals get(ServerLevel world) {
        return world.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(RingTorusPortals::new, RingTorusPortals::read, null), "ringworld_torus_portals");
    }

    public BlockPos lookup(BlockPos entry) { return links.get(Long.toString(entry.asLong())); }
    public void remember(BlockPos entry, BlockPos exit) {
        if (!exit.equals(links.put(Long.toString(entry.asLong()), exit.immutable()))) setDirty();
    }

    // A Nether fall can flow horizontally again after descending each ledge.
    // The fortress regression reached the landing from 14 blocks away.
    public static final int FLOW_MARGIN = 18;

    public static boolean couldFlood(RingGeometry ring, BlockPos origin,
            net.minecraft.core.Direction along, BlockPos flow) {
        if (flow.getY() < origin.getY()) return false;
        double dx = ring.shortestCircumferenceDelta(origin.getX(), flow.getX());
        double dz = ring.deltaZ(origin.getZ(), flow.getZ());
        double first = dx * dx + dz * dz;
        dx -= along.getStepX();
        dz -= along.getStepZ();
        return Math.min(first, dx * dx + dz * dz) <= FLOW_MARGIN * FLOW_MARGIN;
    }

    // Only the creation sweep uses this preference. Never move an existing
    // frame, alter POI ranking or change a return trip to the Overworld.
    // In a standard Nether, aim at most at Y96. Allow eight more blocks
    // for a natural cave, keeping the top of the frame below the roof.
    public static int creationY(int sourceY, int ceilingExclusive) {
        return Math.min(sourceY, ceilingExclusive - 32);
    }

    public static boolean belowRoof(int feetY, int ceilingExclusive) {
        return feetY <= ceilingExclusive - 24;
    }

    public static BlockPos target(RingGeometry ring, BlockPos source, boolean toNether) {
        int c = ring.circumferenceBlocks(), w = ring.widthBlocks();
        // Preserve 8:1 on all three presets. Custom worlds close at the
        // nearest whole cycle so a wrapped coordinate never changes its target.
        int cycles = Math.max(1, (int)Math.round(8.0 * w / c));
        if (toNether) {
            int z = (int)((long)ring.wrapBlockX(source.getX()) * w / ((long)cycles * c));
            return new BlockPos(ring.wrapBlockX(c / 2 - Math.floorDiv(source.getZ(), 8)), source.getY(), z);
        }
        int x = (int)(((long)ring.wrapBlockZ(source.getZ()) * cycles * c / w) % c);
        int band = w / 8;
        int local = Math.floorMod((c / 2 - ring.wrapBlockX(source.getX())) * 8 + band / 2, 2 * band);
        int z = (local < band ? local : 2 * band - 1 - local) - band / 2;
        return new BlockPos(x, source.getY(), z);
    }
}
