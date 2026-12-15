package dev.ringworld.server;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Amortize synchronous EOF changes during sustained generation. Anvil sector
 * ownership is defined by the header, not by EOF. Leave at most 31 extra free
 * sectors for the vanilla allocator. Do not truncate files, change offsets,
 * replace writes, or relax the sync policy.
 */
public final class RingRegionGrowth {
    static final int STEP = 128 * 1024;
    static final long MIN_FREE = 512L << 20;
    private static final ByteBuffer ZERO = ByteBuffer.allocate(1).asReadOnlyBuffer();
    private long observed = -1;
    private boolean disabled;

    public interface Control {
        void ringworld$enableGrowth();
    }

    @FunctionalInterface interface Space { long bytes(Path directory) throws IOException; }
    private final Space free;
    public RingRegionGrowth() { this(path -> Files.getFileStore(path).getUsableSpace()); }
    RingRegionGrowth(Space free) { this.free = free; }

    /** Called under RegionFile's write lock after vanilla commits the chunk. */
    public void afterCommit(FileChannel channel, Path directory) {
        if (disabled) return;
        try {
            long length = channel.size();
            long previous = observed;
            observed = length;
            // Do not pad a lone edit, sparse new region, or unchanged file.
            if (previous < 0 || length <= previous) return;
            long target = nextLength(length);
            if (target == length) return;
            if (free.bytes(directory) < MIN_FREE + STEP) {
                disabled = true;
                return;
            }
            // Same positional zero-padding operation as vanilla's sector pad,
            // strictly beyond existing data. The header never references it.
            if (channel.write(ZERO.duplicate(), target - 1) == 1) observed = target;
            else disabled = true;
        } catch (IOException | SecurityException | UnsupportedOperationException | java.nio.channels.NonWritableChannelException unavailable) {
            // Only the optional padding is best-effort. The actual chunk save
            // has already succeeded. All vanilla save/flush failures propagate.
            disabled = true;
        }
    }

    static long nextLength(long length) {
        if (length < STEP / 2 || length > Integer.MAX_VALUE - STEP) return length;
        return (length + STEP - 1L) & -((long) STEP);
    }
}
