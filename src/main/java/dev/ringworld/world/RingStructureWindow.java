package dev.ringworld.world;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Keep each structure start and all its pieces in the chart in which they were
 * generated. Translate the destination window, never mutate shared piece boxes.
 */
public final class RingStructureWindow {
    private RingStructureWindow() {}

    /**
     * ChunkSerializer rejects references farther than eight chunks using flat
     * distance. Offer the nearest image to its validator only. Do not edit the
     * saved NBT, grant an exception to distant references, or copy piece data.
     */
    public static CompoundTag referenceView(CompoundTag structures, ChunkPos owner, RingGeometry geometry) {
        if (!geometry.toroidal() || !structures.contains("References", Tag.TAG_COMPOUND)
                || owner.x < 0 || owner.x >= geometry.circumferenceChunks()
                || owner.z < 0 || owner.z >= geometry.widthChunks()) return structures;
        CompoundTag refs = structures.getCompound("References");
        CompoundTag copy = null;
        for (String id : refs.getAllKeys()) {
            long[] starts = refs.getLongArray(id);
            long[] translated = null;
            int kept = 0;
            for (int i = 0; i < starts.length; ++i) {
                int x = ChunkPos.getX(starts[i]), z = ChunkPos.getZ(starts[i]);
                if (x < 0 || x >= geometry.circumferenceChunks() || z < 0 || z >= geometry.widthChunks()) {
                    // A stored alias is not a second start. Never promote it to a valid owner.
                    if (translated == null) translated = starts.clone();
                    continue;
                }
                int localX = (int)geometry.nearestImageX(x * 16.0, owner.getMinBlockX()) >> 4;
                int localZ = (int)geometry.nearestImageZ(z * 16.0, owner.getMinBlockZ()) >> 4;
                if (translated == null && (localX != x || localZ != z)) translated = starts.clone();
                if (translated != null) translated[kept] = ChunkPos.asLong(localX, localZ);
                kept++;
            }
            if (translated != null) {
                if (copy == null) copy = refs.copy();
                copy.putLongArray(id, kept == starts.length ? translated : java.util.Arrays.copyOf(translated, kept));
            }
        }
        if (copy == null) return structures;
        CompoundTag view = new CompoundTag();
        view.put("References", copy);
        return view;
    }

    /** Discard validator-only images before returning to chunk storage. */
    public static LongSet canonicalReferences(LongSet validated, RingGeometry geometry) {
        LongSet owners = new LongOpenHashSet(validated.size());
        for (var it = validated.iterator(); it.hasNext();) {
            long start = it.nextLong();
            owners.add(ChunkPos.asLong(Math.floorMod(ChunkPos.getX(start), geometry.circumferenceChunks()),
                    geometry.wrapChunkZ(ChunkPos.getZ(start))));
        }
        return owners;
    }

    public static BlockPos near(BoundingBox piece, int x, int y, int z, RingGeometry geometry) {
        BlockPos center = piece.getCenter();
        return new BlockPos((int) geometry.nearestImageX(x, center.getX()), y,
                (int) geometry.nearestImageZ(z, center.getZ()));
    }

    public static ChunkPos chunk(BoundingBox piece, ChunkPos target, RingGeometry geometry) {
        BlockPos pos = near(piece, target.getMinBlockX(), 0, target.getMinBlockZ(), geometry);
        return new ChunkPos(pos);
    }

    public static BoundingBox window(BoundingBox piece, BoundingBox target, RingGeometry geometry) {
        BlockPos pos = near(piece, target.minX(), target.minY(), target.minZ(), geometry);
        return target.moved(pos.getX() - target.minX(), 0, pos.getZ() - target.minZ());
    }
}
