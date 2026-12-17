package dev.ringworld.world;

import java.nio.file.Path;
import java.util.Random;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/** Independent cell oracle for the derived progress index, including checkpoint removal. */
class RingAtlasChunkPresenceTest {
    private static final RingGeometry GEOMETRY = new RingGeometry(144, 1056);

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 4, 8, 16})
    void editsWireSnapshotAndDiskRetainExactChunkCounts(int step, @TempDir Path directory)
            throws Exception {
        var atlas = new RingTerrainAtlas(GEOMETRY, 19L, step);
        var random = new Random(4511);
        for (int i = 0; i < 15000; i++) {
            atlas.putCell(random.nextInt(atlas.columns()), random.nextInt(atlas.rows()),
                    64, random.nextInt(0x1000000));
        }
        fillChunk(atlas, 0, 0);
        fillChunk(atlas, GEOMETRY.circumferenceChunks() - 1, GEOMETRY.widthChunks() - 1);
        assertCounts(atlas);
        assertTrue(atlas.isChunkPresent(-1, GEOMETRY.widthChunks() - 1));
        assertTrue(atlas.isChunkPresent(GEOMETRY.circumferenceChunks(), 0));
        assertFalse(atlas.isChunkPresent(0, -1));
        assertFalse(atlas.isChunkPresent(0, GEOMETRY.widthChunks()));

        var copy = atlas.snapshot();
        assertCounts(copy);
        assertEquals(atlas.presentChunkCount(), copy.presentChunkCount());
        var wire = new RingTerrainAtlas(GEOMETRY, 19L, step);
        for (int z = 0; z < atlas.tileRows(); z++) for (int x = 0; x < atlas.tileColumns(); x++) {
            wire.applyTile(x, z, atlas.encodeTile(x, z));
            wire.applyTile(x, z, atlas.encodeTile(x, z)); // repeated tiles never double count
        }
        assertCounts(wire);
        assertEquals(atlas.presentChunkCount(), wire.presentChunkCount());
        var empty = new RingTerrainAtlas(GEOMETRY, 19L, step);
        wire.applyTile(0, 0, empty.encodeTile(0, 0)); // absent wire cells preserve cached samples
        assertCounts(wire);
        Path path = directory.resolve("atlas.gz");
        wire.save(path);
        var loaded = RingTerrainAtlas.load(path, GEOMETRY, 19L);
        assertCounts(loaded);
        assertEquals(wire.presentChunkCount(), loaded.presentChunkCount());
        atlas.clear();
        assertEquals(0, atlas.presentCount());
        assertCounts(atlas);
        assertCounts(copy); // no shared derived storage
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 4, 8, 16})
    void repairingReusableCheckpointBuffersCanAddAndRemoveCompleteChunks(int step) {
        var source = new RingTerrainAtlas(GEOMETRY, 19L, step);
        for (int row = 0; row < source.rows(); row++) for (int x = 0; x < source.columns(); x++) {
            source.putCell(x, row, 64, 0x123456);
        }
        var destination = source.snapshot();
        assertEquals((long)GEOMETRY.widthChunks() * GEOMETRY.circumferenceChunks(),
                destination.presentChunkCount());
        source.clear();
        fillChunk(source, 1, 1);
        source.putCell(0, 0, 100, 0xabcdef);
        for (int first = 0; first < source.cellCount(); first += 7919) {
            source.copyCheckpointCells(destination, first, Math.min(7919, source.cellCount() - first));
            assertCounts(destination);
        }
        destination.finishCheckpointCopy(source);
        assertEquals(source.presentChunkCount(), destination.presentChunkCount());
        assertEquals(source.presentCount(), destination.presentCount());
        source.copyCheckpointCells(destination, 0, source.cellCount());
        assertCounts(destination); // identical repairs do not change counters
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 4, 8, 16})
    void halfChunkRimsUseTheChunksContainingPhysicalSampleCentres(int step) {
        var atlas = new RingTerrainAtlas(GEOMETRY, 19L, step);
        // The 144-block band starts at -72 and ends just before +72.
        for (int boundary = -80; boundary <= 80; boundary += 16) {
            int before = 0;
            for (int row = 0; row < atlas.rows(); row++) {
                if (sampleBlockZ(atlas, row) < boundary) before++;
            }
            assertEquals(before, atlas.firstSampleRowAt(boundary));
        }
        assertEquals(step == 16, atlas.isChunkPresent(0, 0));
        assertFalse(atlas.isChunkPresent(0, GEOMETRY.widthChunks() - 1));
        assertCounts(atlas);
    }

    private static int sampleBlockZ(RingTerrainAtlas atlas, int row) {
        return GEOMETRY.minWidthZ() + row * atlas.sampleStep() + atlas.sampleStep() / 2;
    }

    private static void fillChunk(RingTerrainAtlas atlas, int chunkX, int chunkRow) {
        int size = 16 / atlas.sampleStep();
        int chunkZ = GEOMETRY.minChunkZ() + chunkRow;
        for (int row = 0; row < atlas.rows(); row++) {
            if (Math.floorDiv(sampleBlockZ(atlas, row), 16) != chunkZ) continue;
            for (int x = 0; x < size; x++) atlas.putCell(chunkX * size + x, row, 80, 0x789abc);
        }
    }

    private static void assertCounts(RingTerrainAtlas atlas) {
        int across = GEOMETRY.widthChunks();
        int along = GEOMETRY.circumferenceChunks();
        var missing = new boolean[along * across];
        for (int row = 0; row < atlas.rows(); row++) {
            int chunkRow = Math.floorDiv(sampleBlockZ(atlas, row), 16) - GEOMETRY.minChunkZ();
            for (int x = 0; x < atlas.columns(); x++) {
                if (atlas.hasCell(x, row)) continue;
                int chunkX = (x * atlas.sampleStep() + atlas.sampleStep() / 2) / 16;
                missing[chunkX * across + chunkRow] = true;
            }
        }
        int complete = 0;
        int firstMissing = missing.length;
        for (int i = 0; i < missing.length; i++) {
            boolean expected = !missing[i];
            assertEquals(expected, atlas.isChunkPresent(i / across, i % across));
            if (expected) complete++;
            else firstMissing = Math.min(firstMissing, i);
        }
        assertEquals(complete, atlas.presentChunkCount());
        assertEquals(firstMissing, atlas.firstMissingChunkIndex());
    }
}
