package dev.ringworld.server;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static java.nio.file.StandardOpenOption.*;
import static org.junit.jupiter.api.Assertions.*;

class RingRegionGrowthTest {
    @Test void boundedWithoutOverflowOrSmallRegionExpansion() {
        int step = RingRegionGrowth.STEP;
        for (long size : new long[]{0, 4096, 65535, step, Integer.MAX_VALUE - 1L, Long.MAX_VALUE})
            assertEquals(size, RingRegionGrowth.nextLength(size));
        assertEquals(step, RingRegionGrowth.nextLength(65536));
        assertEquals(2L * step, RingRegionGrowth.nextLength(step + 1L));
        for (long size = 65536; size < Integer.MAX_VALUE - step; size += 4093) {
            long end = RingRegionGrowth.nextLength(size);
            assertTrue(end >= size && end - size < step && end % 4096 == 0);
        }
    }

    @Test void preservesHeaderPayloadPositionAndReusedSectors(@TempDir Path temp) throws IOException {
        var growth = new RingRegionGrowth(p -> Long.MAX_VALUE);
        var path = temp.resolve("sample.mca");
        byte[] source = new byte[81333];
        new Random(99).nextBytes(source);
        try (FileChannel file = FileChannel.open(path, CREATE_NEW, WRITE, READ, DSYNC)) {
            file.write(ByteBuffer.wrap(source, 0, 80000));
            growth.afterCommit(file, temp);
            assertEquals(80000, file.size());
            file.write(ByteBuffer.wrap(source, 80000, source.length - 80000));
            growth.afterCommit(file, temp);
            assertEquals(source.length, file.position());
            assertEquals(RingRegionGrowth.STEP, file.size());
            source[12512] = 45;
            file.write(ByteBuffer.wrap(source, 12512, 1), 12512);
            growth.afterCommit(file, temp);
            assertEquals(RingRegionGrowth.STEP, file.size());
        }
        byte[] actual = Files.readAllBytes(path);
        assertArrayEquals(source, java.util.Arrays.copyOf(actual, source.length));
        assertEquals(0, actual[actual.length - 1]);
    }

    @Test void lowSpaceAndUnavailableStoreLeaveJustTheNativeBytes(@TempDir Path temp) throws IOException {
        for (var growth : new RingRegionGrowth[]{new RingRegionGrowth(p -> RingRegionGrowth.MIN_FREE),
                new RingRegionGrowth(p -> { throw new IOException("unavailable"); })}) {
            try (FileChannel file = FileChannel.open(Files.createTempFile(temp, "safe", ".mca"), WRITE)) {
                for (int i = 70000; i < 90000; i += 1000) {
                    file.write(ByteBuffer.wrap(new byte[]{1}), i);
                    growth.afterCommit(file, temp);
                    assertEquals(i + 1, file.size());
                }
            }
        }
    }
}
