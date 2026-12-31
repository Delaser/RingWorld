package dev.ringworld.world;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RingTerrainAtlasTest {
    /** Pure atlas fixture only; no physical cylinder is constructed from this geometry. */
    private static final RingGeometry GEOMETRY = new RingGeometry(320, 1_024);
    private static final long HASH = 0x1234_5678_9ABC_DEF0L;

    @Test
    void cacheIdentityTracksContentAcrossCopiesAndRestart(@TempDir Path dir) throws Exception {
        var first = new RingTerrainAtlas(GEOMETRY, HASH);
        first.putCell(3, 0, 60, 42, 2, 11, 4);
        var fork = first.snapshot();
        fork.putCell(3, 0, 60, 42, 2, 12, 4);
        first.advanceRevision();
        fork.advanceRevision();
        var path = dir.resolve("cache.gz");
        first.save(path);
        assertTrue(RingTerrainAtlas.loadMatchingCache(path, GEOMETRY, HASH, fork.revision(), 1, fork.contentFingerprint()).isEmpty());
        assertTrue(RingTerrainAtlas.loadMatchingCache(path, GEOMETRY, HASH, first.revision(), 1, first.contentFingerprint()).isPresent());
        fork.putCell(3, 0, 60, 42, 2, 11, 4);
        assertEquals(first.contentFingerprint(), fork.contentFingerprint());
        fork.invalidateCell(3, 0);
        assertEquals(0L, fork.contentFingerprint());
        assertTrue(fork.populatedTiles().isEmpty());
        assertEquals(1, first.populatedTiles().cardinality());
    }

    @Test
    void sameCountAndRevisionMustNotHideAnUncopiedChange(@TempDir Path dir) throws Exception {
        var live = new RingTerrainAtlas(GEOMETRY, HASH);
        live.putCell(1023, 0, 68, 0x112233, 3, 0x334455, 2);
        live.putCell(0, 1, 84, 0x654321);
        var checkpoint = live.snapshot();
        long prior = checkpoint.contentFingerprint();
        live.putCell(1023, 0, 68, 0x112233, 4, 0x334455, 2);
        assertEquals(live.presentCount(), checkpoint.presentCount());
        assertEquals(live.revision(), checkpoint.revision());
        assertThrows(IllegalStateException.class,
                () -> checkpoint.finishCheckpointCopy(live));
        assertEquals(prior, checkpoint.contentFingerprint());
        live.advanceRevision();
        live.copyCheckpointCells(checkpoint, 1023, 2);
        live.copyCheckpointCells(checkpoint, 1023, 2);
        checkpoint.finishCheckpointCopy(live);
        var file = dir.resolve("repaired.gz");
        checkpoint.save(file);
        var saved = RingTerrainAtlas.load(file, GEOMETRY, HASH);
        assertEquals(live.revision(), saved.revision());
        assertEquals(live.contentFingerprint(), saved.contentFingerprint());
        assertEquals(live.contentFingerprint(), checkpoint.contentFingerprint());
    }

    @Test
    void partialChunkCountsFollowSnapshotRepairAndReload(@TempDir Path dir) throws Exception {
        var geometry = new RingGeometry(144, 2048);
        var live = new RingTerrainAtlas(geometry, HASH, 8);
        live.putCell(0, 0, 70, 1);
        var checkpoint = live.snapshot();
        live.putCell(1, 0, 70, 1);
        assertEquals(1, live.presentChunkCount());
        assertEquals(0, checkpoint.presentChunkCount());
        live.copyCheckpointCells(checkpoint, 1, 1);
        checkpoint.finishCheckpointCopy(live);
        assertEquals(1, checkpoint.presentChunkCount());
        live.invalidateCell(0, 0);
        assertEquals(0, live.presentChunkCount());
        assertEquals(1, checkpoint.presentChunkCount());
        Path path = dir.resolve("partial.gz");
        checkpoint.save(path);
        assertEquals(1, RingTerrainAtlas.load(path, geometry, HASH).presentChunkCount());
        live.copyCheckpointCells(checkpoint, 0, 1);
        assertEquals(0, checkpoint.presentChunkCount());
    }

    @Test
    void anUnavailableDirtyCellStaysMissingAfterCheckpointAndIsRetried(@TempDir Path dir) throws Exception {
        var atlas = new RingTerrainAtlas(GEOMETRY, HASH, 1);
        atlas.putCell(8, 7, 91, 0x123456);
        var before = atlas.snapshot();
        assertTrue(atlas.invalidateCell(8, 7));
        assertFalse(atlas.invalidateCell(8, 7));
        assertTrue(before.hasCell(8, 7));
        assertEquals(0, atlas.presentCount());
        Path path = dir.resolve("atlas.gz");
        atlas.save(path);
        var reopened = RingTerrainAtlas.load(path, GEOMETRY, HASH);
        assertFalse(reopened.hasCell(8, 7));
        assertFalse(reopened.isChunkPresent(0, 0));
    }

    @Test
    void sharedPagesStayIndependentThroughCheckpointWritesAndClear() {
        RingTerrainAtlas original = new RingTerrainAtlas(GEOMETRY, HASH);
        original.putCell(1023, 0, 80, 0x010203);
        original.putCell(0, 1, 81, 0x123456);
        RingTerrainAtlas first = original.snapshot();
        RingTerrainAtlas second = first.snapshot();
        first.putCell(0, 1, 82, 0xffffff);
        original.clear();
        original.copyCheckpointCells(first, 1023, 2);
        assertEquals(0, first.presentCount());
        assertEquals(0x010203, second.cellColor(1023, 0));
        assertEquals(0x123456, second.cellColor(0, 1));
        second.putCell(1023, 0, 77, 0xaabbcc);
        assertFalse(original.hasCell(1023, 0));
        assertFalse(first.hasCell(1023, 0));
    }

    @Test
    void fixedMasterIdentityMatchesQualificationReader() {
        var legacy = new RingWorldSettings(416, 2048, 155_088_888L, 160, 64, 4, 3);
        assertEquals("1954828054372612691", Long.toUnsignedString(RingTerrainAtlas.worldHash(legacy)));
        var current = new RingWorldSettings(256, 16384, -7617918596273893784L, 160, 64, 4,
                new RingWallStyle(7, RingWallStyle.Palette.fromId(4), RingWallStyle.Pattern.fromId(3), 10, 1),
                RingWorldGenerationSettings.DEFAULT.withAtlasFidelity(RingAtlasFidelity.VERY_HIGH), 5);
        assertEquals("12595855380162204875", Long.toUnsignedString(RingTerrainAtlas.worldHash(current)));
        assertEquals(1, new RingTerrainAtlas(legacy.geometry(), RingTerrainAtlas.worldHash(legacy)).sampleStep());
    }

    @Test
    void samplesContinuouslyAcrossCircumferenceSeam() {
        RingTerrainAtlas atlas = new RingTerrainAtlas(GEOMETRY, HASH, 8);
        int z = GEOMETRY.minWidthZ() + 4;
        atlas.putBlockSample(4, z, 80, 0x204060);
        atlas.putBlockSample(1_020, z, 80, 0x204060);

        RingTerrainAtlas.SurfaceSample before = atlas.sample(-0.01, z);
        RingTerrainAtlas.SurfaceSample after = atlas.sample(GEOMETRY.circumferenceBlocks() - 0.01, z);

        assertTrue(before.present());
        assertEquals(before.height(), after.height(), 1.0e-9);
        assertEquals(before.color(), after.color());
    }

    @Test
    void bilinearlyInterpolatesRealHeightAndColour() {
        RingTerrainAtlas atlas = new RingTerrainAtlas(GEOMETRY, HASH, 8);
        int z0 = GEOMETRY.minWidthZ() + 4;
        atlas.putBlockSample(4, z0, 64, 0x000000, 0);
        atlas.putBlockSample(12, z0, 96, 0x804020, 4);
        atlas.putBlockSample(4, z0 + 8, 96, 0x408020, 8);
        atlas.putBlockSample(12, z0 + 8, 128, 0xC0C040, 12);

        RingTerrainAtlas.SurfaceSample center = atlas.sample(8, z0 + 4);

        assertEquals(96.0, center.height(), 1.0e-9);
        assertEquals(0x606020, center.color());
        assertEquals(6.0, center.blockLight(), 1.0e-9);
        assertEquals(1.0, center.coverage(), 1.0e-9);
    }

    @Test
    void tileAndDiskRoundTripsPreserveMissingCells(@TempDir Path directory) throws Exception {
        RingTerrainAtlas source = new RingTerrainAtlas(GEOMETRY, HASH, 8);
        int z = GEOMETRY.minWidthZ() + 4;
        source.putBlockSample(4, z, 77, 0xABCDEF, 13);

        RingTerrainAtlas tiled = new RingTerrainAtlas(GEOMETRY, HASH, 8);
        assertTrue(tiled.applyTile(0, 0, source.encodeTile(0, 0)));
        assertFalse(tiled.applyTile(0, 0, source.encodeTile(0, 0)));
        assertEquals(1, tiled.presentCount());
        assertEquals(0xABCDEF, tiled.sample(4, z).color());
        assertEquals(13.0, tiled.sample(4, z).blockLight(), 1.0e-9);
        assertFalse(tiled.isComplete());

        Path cache = directory.resolve("atlas.rwat.gz");
        tiled.save(cache);
        RingTerrainAtlas loaded = RingTerrainAtlas.load(cache, GEOMETRY, HASH);
        assertEquals(tiled.presentCount(), loaded.presentCount());
        assertEquals(77.0, loaded.sample(4, z).height(), 1.0e-9);
        assertEquals(13, loaded.cellBlockLight(0, 0));
        assertFalse(loaded.hasCell(1, 0));
    }

    @Test
    void staleCacheSkipsCellBodyButMatchingRevisionRequiresIt(@TempDir Path directory) throws Exception {
        RingTerrainAtlas atlas = new RingTerrainAtlas(GEOMETRY, HASH, 8);
        Path cache = directory.resolve("client.rwat.gz");
        atlas.save(cache);
        assertTrue(RingTerrainAtlas.loadIfRevisionMatches(cache, GEOMETRY, HASH, 0).isPresent());
        byte[] header;
        try (var input = new java.util.zip.GZIPInputStream(Files.newInputStream(cache))) {
            header = input.readNBytes(44);
        }
        try (var output = new GZIPOutputStream(Files.newOutputStream(cache))) {
            output.write(header);
        }
        assertTrue(RingTerrainAtlas.loadIfRevisionMatches(cache, GEOMETRY, HASH, 1).isEmpty());
        assertTrue(RingTerrainAtlas.loadMatchingCache(cache, GEOMETRY, HASH, 0, 2, 0).isEmpty());
        assertTrue(RingTerrainAtlas.loadJoinCandidate(cache, GEOMETRY, HASH, 1, 2, 0).isEmpty());
        assertThrows(java.io.EOFException.class,
                () -> RingTerrainAtlas.loadJoinCandidate(cache, GEOMETRY, HASH, 1, 8, 0));
        assertThrows(java.io.EOFException.class,
                () -> RingTerrainAtlas.loadIfRevisionMatches(cache, GEOMETRY, HASH, 0));
    }

    @Test
    void committedRevisionSurvivesDiskAndRejectsRollback(@TempDir Path directory) throws Exception {
        RingTerrainAtlas atlas = new RingTerrainAtlas(GEOMETRY, HASH, 8);
        assertTrue(atlas.commitRevision(4L));
        assertFalse(atlas.commitRevision(4L));
        assertFalse(atlas.commitRevision(3L));

        Path cache = directory.resolve("revisioned.rwat.gz");
        atlas.save(cache);
        RingTerrainAtlas loaded = RingTerrainAtlas.load(cache, GEOMETRY, HASH);

        assertEquals(4L, loaded.revision());
        assertThrows(java.io.IOException.class, () -> loaded.commitRevision(-1L));
    }

    @Test
    void revisionedTileBatchConvergesIdenticallyOnMultipleClients() throws Exception {
        RingTerrainAtlas server = new RingTerrainAtlas(GEOMETRY, HASH, 8);
        RingTerrainAtlas first = new RingTerrainAtlas(GEOMETRY, HASH, 8);
        RingTerrainAtlas second = new RingTerrainAtlas(GEOMETRY, HASH, 8);
        int z = GEOMETRY.minWidthZ() + 4;
        server.putBlockSample(4, z, 201, 0xF6D03D);
        server.advanceRevision();
        byte[] tile = server.encodeTile(0, 0);

        assertTrue(first.applyTile(0, 0, tile));
        assertTrue(second.applyTile(0, 0, tile));
        assertTrue(first.commitRevision(server.revision()));
        assertTrue(second.commitRevision(server.revision()));

        assertEquals(server.revision(), first.revision());
        assertEquals(first.revision(), second.revision());
        assertArrayEquals(first.encodeTile(0, 0), second.encodeTile(0, 0));
    }

    @Test
    void snapshotIsIndependentFromLaterLiveUpdates() {
        RingTerrainAtlas live = new RingTerrainAtlas(GEOMETRY, HASH, 8);
        int z = GEOMETRY.minWidthZ() + 4;
        live.putBlockSample(4, z, 80, 0x123456);
        live.advanceRevision();

        RingTerrainAtlas snapshot = live.snapshot();
        live.putBlockSample(4, z, 96, 0xABCDEF);
        live.advanceRevision();

        assertEquals(80, snapshot.cellHeight(0, 0));
        assertEquals(0x123456, snapshot.cellColor(0, 0));
        assertEquals(1L, snapshot.revision());
        assertEquals(96, live.cellHeight(0, 0));
        assertEquals(2L, live.revision());
    }

    @Test
    void completedChunkCountRemainsExactAcrossSamplingStepsAndClear() {
        for (int step : new int[]{1, 2, 4, 8}) {
            RingTerrainAtlas atlas = new RingTerrainAtlas(GEOMETRY, HASH, step);
            assertEquals(0, atlas.presentChunkCount());
            int z0 = GEOMETRY.minWidthZ();
            for (int z = 0; z < GEOMETRY.widthBlocks(); z += step) {
                for (int x = 0; x < GEOMETRY.circumferenceBlocks(); x += step) {
                    if (x != 0 || z != 0) atlas.putBlockSample(x, z0 + z, 70, 0x556677);
                }
            }
            long total = (long)GEOMETRY.circumferenceChunks() * GEOMETRY.widthChunks();
            assertFalse(atlas.isComplete());
            assertEquals(total - 1, atlas.presentChunkCount());
            atlas.putBlockSample(0, z0, 70, 0x556677);
            assertTrue(atlas.isComplete());
            assertEquals(total, atlas.presentChunkCount());
            atlas.clear();
            assertEquals(0, atlas.presentChunkCount());
        }
    }

    @Test
    void chunkCoverageAdvancesOnlyAfterEveryCellArrives() {
        RingTerrainAtlas atlas = new RingTerrainAtlas(GEOMETRY, HASH, 8);
        int firstZ = GEOMETRY.minWidthZ();
        assertFalse(atlas.isChunkPresent(0, 0));
        for (int z = 4; z < 16; z += 8) {
            for (int x = 4; x < 16; x += 8) {
                atlas.putBlockSample(x, firstZ + z, 70, 0x556677);
            }
        }
        assertTrue(atlas.isChunkPresent(0, 0));
        assertEquals(1, atlas.firstMissingChunkIndex());
    }

    @Test
    void incompleteServerTileCannotEraseMoreCompleteClientCache() throws Exception {
        RingTerrainAtlas cached = new RingTerrainAtlas(GEOMETRY, HASH, 8);
        int z = GEOMETRY.minWidthZ() + 4;
        cached.putBlockSample(4, z, 91, 0x123456);
        RingTerrainAtlas emptyServer = new RingTerrainAtlas(GEOMETRY, HASH, 8);

        assertFalse(cached.applyTile(0, 0, emptyServer.encodeTile(0, 0)));

        assertEquals(1, cached.presentCount());
        assertEquals(91.0, cached.sample(4, z).height(), 1.0e-9);
        assertEquals(0x123456, cached.sample(4, z).color());
    }

    @Test
    void tileApplyReportsChangedPresentCells() throws Exception {
        RingTerrainAtlas source = new RingTerrainAtlas(GEOMETRY, HASH, 8);
        RingTerrainAtlas client = new RingTerrainAtlas(GEOMETRY, HASH, 8);
        int z = GEOMETRY.minWidthZ() + 4;
        source.putBlockSample(4, z, 80, 0x112233, 2);

        assertTrue(client.applyTile(0, 0, source.encodeTile(0, 0)));
        assertFalse(client.applyTile(0, 0, source.encodeTile(0, 0)));

        source.putBlockSample(4, z, 81, 0x445566, 14);
        assertTrue(client.applyTile(0, 0, source.encodeTile(0, 0)));
        assertEquals(81.0, client.sample(4, z).height());
        assertEquals(0x445566, client.sample(4, z).color());
        assertEquals(14, client.cellBlockLight(0, 0));
    }

    @Test
    void rejectsOutOfRangeBlockLight() {
        assertThrows(IllegalArgumentException.class,
                () -> new RingTerrainAtlas(GEOMETRY, HASH, 8)
                        .putCell(0, 0, 70, 0x123456, 16));
    }

    @Test
    void worldHashChangesWithImmutableGeometryOrSeed() {
        RingWorldSettings first = new RingWorldSettings(320, 1_024, 123L, 160, 1);
        RingWorldSettings differentSeed = new RingWorldSettings(320, 1_024, 124L, 160, 1);
        RingWorldSettings differentLength = new RingWorldSettings(320, 1_040, 123L, 160, 1);
        RingWorldSettings differentWall = new RingWorldSettings(320, 1_024, 123L, 176, 1);
        RingWorldSettings legacyMapping = new RingWorldSettings(
                320, 1_024, 123L, 160, 64,
                RingTerrainNoiseMapping.LEGACY_AXIAL, RingWorldSettings.FORMAT_VERSION);
        RingWorldSettings annularMapping = new RingWorldSettings(
                320, 1_024, 123L, 160, 64,
                RingTerrainNoiseMapping.ANNULAR, RingWorldSettings.FORMAT_VERSION);
        RingWorldSettings completeMapping = new RingWorldSettings(
                320, 1_024, 123L, 160, 64,
                RingTerrainNoiseMapping.ANNULAR_COMPLETE, RingWorldSettings.FORMAT_VERSION);
        RingWorldSettings completeV2Mapping = new RingWorldSettings(
                320, 1_024, 123L, 160, 64,
                RingTerrainNoiseMapping.ANNULAR_COMPLETE_V2, RingWorldSettings.FORMAT_VERSION);

        assertFalse(RingTerrainAtlas.worldHash(first) == RingTerrainAtlas.worldHash(differentSeed));
        assertFalse(RingTerrainAtlas.worldHash(first) == RingTerrainAtlas.worldHash(differentLength));
        assertFalse(RingTerrainAtlas.worldHash(first) == RingTerrainAtlas.worldHash(differentWall));
        assertFalse(RingTerrainAtlas.worldHash(legacyMapping)
                == RingTerrainAtlas.worldHash(annularMapping));
        assertFalse(RingTerrainAtlas.worldHash(annularMapping)
                == RingTerrainAtlas.worldHash(completeMapping));
        assertFalse(RingTerrainAtlas.worldHash(completeMapping)
                == RingTerrainAtlas.worldHash(completeV2Mapping));
    }

    @Test
    void legacyMappingAtlasIsRejectedForTheSameAnnularWorldGeometry(@TempDir Path directory)
            throws Exception {
        RingWorldSettings legacy = new RingWorldSettings(
                GEOMETRY.widthBlocks(), GEOMETRY.circumferenceBlocks(), 123L, 160, 64,
                RingTerrainNoiseMapping.LEGACY_AXIAL, RingWorldSettings.FORMAT_VERSION);
        RingWorldSettings annular = new RingWorldSettings(
                GEOMETRY.widthBlocks(), GEOMETRY.circumferenceBlocks(), 123L, 160, 64,
                RingTerrainNoiseMapping.ANNULAR, RingWorldSettings.FORMAT_VERSION);
        Path current = directory.resolve("dimension/data/ringworld/atlas.rwat.gz");
        Path legacyPath = directory.resolve("data/atlas.rwat.gz");
        RingTerrainAtlas oldAtlas = new RingTerrainAtlas(
                GEOMETRY, RingTerrainAtlas.worldHash(legacy));
        oldAtlas.putCell(0, 0, 70, 0x123456);
        oldAtlas.save(current);

        RingTerrainAtlas.StorageLoad storage = RingTerrainAtlas.loadStorage(
                current, legacyPath, GEOMETRY, RingTerrainAtlas.worldHash(annular));

        assertEquals(RingTerrainAtlas.StorageStatus.INVALID_CURRENT, storage.status());
        assertEquals(0, storage.atlas().presentCount());
        assertEquals(RingTerrainAtlas.worldHash(annular), storage.atlas().worldHash());
    }

    @Test
    void shippedFormatTwoAtlasIsRejectedAfterLegacySettingsMigration(@TempDir Path directory)
            throws Exception {
        RingWorldSettings alpha = new RingWorldSettings(
                GEOMETRY.widthBlocks(), GEOMETRY.circumferenceBlocks(), 123L, 160, 64,
                RingTerrainNoiseMapping.LEGACY_AXIAL, 2);
        RingWorldSettings upgraded = RingWorldSettings.upgradeToCurrentFormat(alpha);
        // Frozen from the public alpha-3 fingerprint-v1/settings-format-2 algorithm.
        long shippedAlphaWorldHash = 0xAB21_6FD5_047B_650EL;
        Path current = directory.resolve("dimension/data/ringworld/atlas.rwat.gz");
        Path legacyPath = directory.resolve("data/atlas.rwat.gz");
        RingTerrainAtlas alphaAtlas = new RingTerrainAtlas(GEOMETRY, shippedAlphaWorldHash);
        alphaAtlas.putCell(0, 0, 70, 0x123456);
        alphaAtlas.save(current);

        assertEquals(RingTerrainNoiseMapping.LEGACY_AXIAL, upgraded.terrainNoiseMapping());
        assertFalse(shippedAlphaWorldHash == RingTerrainAtlas.worldHash(upgraded));

        RingTerrainAtlas.StorageLoad storage = RingTerrainAtlas.loadStorage(
                current, legacyPath, GEOMETRY, RingTerrainAtlas.worldHash(upgraded));

        assertEquals(RingTerrainAtlas.StorageStatus.INVALID_CURRENT, storage.status());
        assertEquals(0, storage.atlas().presentCount());
        assertEquals(RingTerrainAtlas.worldHash(upgraded), storage.atlas().worldHash());
    }

    @Test
    void allocationBudgetIsEnforcedInsideTheAtlasToo() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> new RingTerrainAtlas(
                        new RingGeometry(1_048_576, 1_048_576), HASH));

        assertTrue(exception.getMessage().contains("terrain atlas requires"));
    }

    @Test
    void aWrongGridCannotReplaceTheRequestedStorageOrMigrate(@TempDir Path dir) throws Exception {
        Path current = dir.resolve("current");
        Path legacy = dir.resolve("legacy");
        var wrong = new RingTerrainAtlas(GEOMETRY, HASH, 8);
        wrong.putCell(0, 0, 66, 0x123456);
        wrong.save(legacy);
        var rejected = RingTerrainAtlas.loadStorage(current, legacy, GEOMETRY, HASH, 2);
        assertEquals(RingTerrainAtlas.StorageStatus.INVALID_LEGACY, rejected.status());
        assertEquals(2, rejected.atlas().sampleStep());
        assertFalse(Files.exists(current));

        wrong.save(current);
        var correct = new RingTerrainAtlas(GEOMETRY, HASH, 2);
        correct.putCell(0, 0, 77, 0xabcdef);
        correct.save(legacy);
        var authoritative = RingTerrainAtlas.loadStorage(current, legacy, GEOMETRY, HASH, 2);
        assertEquals(RingTerrainAtlas.StorageStatus.INVALID_CURRENT, authoritative.status());
        assertEquals(2, authoritative.atlas().sampleStep());
        assertEquals(0, authoritative.atlas().presentCount());
        assertEquals(8, RingTerrainAtlas.load(current, GEOMETRY, HASH).sampleStep());

        correct.save(current);
        var accepted = RingTerrainAtlas.loadStorage(current, legacy, GEOMETRY, HASH, 2);
        assertEquals(RingTerrainAtlas.StorageStatus.CURRENT, accepted.status());
        assertEquals(77, accepted.atlas().cellHeight(0, 0));
    }

    @Test
    void diskRejectsInvalidPresenceEvenWhenTheGzipChecksumIsCorrect(@TempDir Path dir) throws Exception {
        var path = dir.resolve("invalid.rwat.gz");
        new RingTerrainAtlas(GEOMETRY, HASH, 8).save(path);
        byte[] raw;
        try (var in = new java.util.zip.GZIPInputStream(Files.newInputStream(path))) {
            raw = in.readAllBytes();
        }
        raw[raw.length - 12] = 2;
        try (var out = new GZIPOutputStream(Files.newOutputStream(path))) {
            out.write(raw);
        }
        assertThrows(java.io.IOException.class, () -> RingTerrainAtlas.load(path, GEOMETRY, HASH));
    }

    @Test
    void freshStorageStartsEmptyWithoutCreatingAFile(@TempDir Path directory) {
        Path current = directory.resolve("dimension/data/ringworld/atlas.rwat.gz");
        Path legacy = directory.resolve("data/atlas.rwat.gz");

        RingTerrainAtlas.StorageLoad storage =
                RingTerrainAtlas.loadStorage(current, legacy, GEOMETRY, HASH);

        assertEquals(RingTerrainAtlas.StorageStatus.FRESH, storage.status());
        assertEquals(0, storage.atlas().presentCount());
        assertFalse(Files.exists(current));
    }

    @Test
    void validLegacyAtlasMigratesOnceToDimensionStorage(@TempDir Path directory)
            throws Exception {
        Path current = directory.resolve("dimension/data/ringworld/atlas.rwat.gz");
        Path legacy = directory.resolve("data/atlas.rwat.gz");
        RingTerrainAtlas source = new RingTerrainAtlas(GEOMETRY, HASH, 8);
        int z = GEOMETRY.minWidthZ() + 4;
        source.putBlockSample(4, z, 88, 0x778899);
        source.save(legacy);

        RingTerrainAtlas.StorageLoad migrated =
                RingTerrainAtlas.loadStorage(current, legacy, GEOMETRY, HASH);
        RingTerrainAtlas.StorageLoad reloaded =
                RingTerrainAtlas.loadStorage(current, legacy, GEOMETRY, HASH);

        assertEquals(RingTerrainAtlas.StorageStatus.MIGRATED_LEGACY, migrated.status());
        assertEquals(88.0, migrated.atlas().sample(4, z).height(), 1.0e-9);
        assertTrue(Files.isRegularFile(current));
        assertEquals(RingTerrainAtlas.StorageStatus.CURRENT, reloaded.status());
    }

    @Test
    void corruptLegacyAtlasIsRejectedWithoutCreatingCurrentState(@TempDir Path directory)
            throws Exception {
        Path current = directory.resolve("dimension/data/ringworld/atlas.rwat.gz");
        Path legacy = directory.resolve("data/atlas.rwat.gz");
        Files.createDirectories(legacy.getParent());
        Files.write(legacy, new byte[] {1, 2, 3});

        RingTerrainAtlas.StorageLoad storage =
                RingTerrainAtlas.loadStorage(current, legacy, GEOMETRY, HASH);

        assertEquals(RingTerrainAtlas.StorageStatus.INVALID_LEGACY, storage.status());
        assertEquals(0, storage.atlas().presentCount());
        assertFalse(Files.exists(current));
    }

    @Test
    void interruptedWriteDoesNotBlockValidatedLegacyMigration(@TempDir Path directory)
            throws Exception {
        Path current = directory.resolve("dimension/data/ringworld/atlas.rwat.gz");
        Path temporary = current.resolveSibling(current.getFileName() + ".tmp");
        Path legacy = directory.resolve("data/atlas.rwat.gz");
        RingTerrainAtlas source = new RingTerrainAtlas(GEOMETRY, HASH, 8);
        source.putCell(0, 0, 70, 0x123456);
        source.save(legacy);
        Files.createDirectories(temporary.getParent());
        Files.write(temporary, new byte[] {9, 9, 9});

        RingTerrainAtlas.StorageLoad storage =
                RingTerrainAtlas.loadStorage(current, legacy, GEOMETRY, HASH);

        assertEquals(RingTerrainAtlas.StorageStatus.MIGRATED_LEGACY, storage.status());
        assertTrue(Files.isRegularFile(current));
        assertFalse(Files.exists(temporary));
    }

    @Test
    void invalidCurrentAtlasNeverFallsBackToLegacy(@TempDir Path directory)
            throws Exception {
        Path current = directory.resolve("dimension/data/ringworld/atlas.rwat.gz");
        Path legacy = directory.resolve("data/atlas.rwat.gz");
        RingTerrainAtlas legacyAtlas = new RingTerrainAtlas(GEOMETRY, HASH, 8);
        legacyAtlas.putCell(0, 0, 70, 0x123456);
        legacyAtlas.save(legacy);
        Files.createDirectories(current.getParent());
        Files.write(current, new byte[] {4, 5, 6});

        RingTerrainAtlas.StorageLoad storage =
                RingTerrainAtlas.loadStorage(current, legacy, GEOMETRY, HASH);

        assertEquals(RingTerrainAtlas.StorageStatus.INVALID_CURRENT, storage.status());
        assertEquals(0, storage.atlas().presentCount());
    }

    @Test
    void legacyAtlasWithDifferentWorldHashIsNeverMigrated(@TempDir Path directory)
            throws Exception {
        Path current = directory.resolve("dimension/data/ringworld/atlas.rwat.gz");
        Path legacy = directory.resolve("data/atlas.rwat.gz");
        new RingTerrainAtlas(GEOMETRY, HASH + 1).save(legacy);

        RingTerrainAtlas.StorageLoad storage =
                RingTerrainAtlas.loadStorage(current, legacy, GEOMETRY, HASH);

        assertEquals(RingTerrainAtlas.StorageStatus.INVALID_LEGACY, storage.status());
        assertEquals(HASH, storage.atlas().worldHash());
        assertFalse(Files.exists(current));
    }

    @Test
    void oldFormatLegacyAtlasIsInvalidatedInsteadOfMigrated(@TempDir Path directory)
            throws Exception {
        Path current = directory.resolve("dimension/data/ringworld/atlas.rwat.gz");
        Path legacy = directory.resolve("data/atlas.rwat.gz");
        Files.createDirectories(legacy.getParent());
        try (DataOutputStream output = new DataOutputStream(new GZIPOutputStream(
                new BufferedOutputStream(Files.newOutputStream(legacy))))) {
            output.writeInt(0x52574154);
            output.writeInt(RingTerrainAtlas.FORMAT_VERSION - 1);
        }

        RingTerrainAtlas.StorageLoad storage =
                RingTerrainAtlas.loadStorage(current, legacy, GEOMETRY, HASH);

        assertEquals(RingTerrainAtlas.StorageStatus.INVALID_LEGACY, storage.status());
        assertEquals(0, storage.atlas().presentCount());
        assertFalse(Files.exists(current));
    }

    @Test
    void integratedJoinRequiresExactContentAndSeparatesBothWriters() {
        var g = GEOMETRY;
        var live = new RingTerrainAtlas(g, 615, 2);
        assertTrue(live.snapshotIfMatching(g, 615, 0, 2, live.contentFingerprint()).isEmpty());
        for (int z = 0; z < live.rows(); z++) for (int x = 0; x < live.columns(); x++) {
            live.putCell(x, z, 63, 0x112233, 12, 0x234567, 5);
        }
        long initial = live.advanceRevision();
        long fingerprint = live.contentFingerprint();
        assertTrue(live.snapshotIfMatching(g, 616, initial, 2, fingerprint).isEmpty());
        assertTrue(live.snapshotIfMatching(new RingGeometry(128, 1024), 615, initial, 2, fingerprint).isEmpty());
        assertTrue(live.snapshotIfMatching(g, 615, initial, 1, fingerprint).isEmpty());
        assertTrue(live.snapshotIfMatching(g, 615, initial - 1, 2, fingerprint).isEmpty());
        var client = live.snapshotIfMatching(g, 615, initial, 2, fingerprint).orElseThrow();
        live.putCell(0, 0, 64, 0x331122);
        assertTrue(live.snapshotIfMatching(g, 615, initial, 2, fingerprint).isEmpty());
        assertEquals(63, client.cellHeight(0, 0));
        assertEquals(fingerprint, client.contentFingerprint());
        assertEquals(initial, client.revision());
        client.invalidateCell(1, 0);
        assertTrue(live.hasCell(1, 0));
        assertTrue(live.isComplete());
        assertFalse(client.isComplete());
    }

    @Test
    void malformedTilesDoNotPublishPartialEdits() throws Exception {
        var g = new RingGeometry(144, 1040);
        var source = new RingTerrainAtlas(g, HASH, 8);
        var target = new RingTerrainAtlas(g, HASH, 8);
        for (int z = 0; z < source.rows(); z++) for (int x = 0; x < source.columns(); x++) {
            source.putCell(x, z, 90 + z, 0x223344, 6, 0x001124, 9, 0x820a);
        }
        for (int tx : new int[]{0, source.tileColumns() - 1}) for (int tz : new int[]{0, source.tileRows() - 1}) {
            int x = tx * RingTerrainAtlas.TILE_SIZE, z = tz * RingTerrainAtlas.TILE_SIZE;
            target.putCell(x, z, -7, 0x5a5a5a, 15, 0x019822, 3, 0x0123);
            byte[] data = source.encodeTile(tx, tz);
            byte[] original = target.encodeTile(tx, tz);
            long previous = target.contentFingerprint();
            int present = target.presentCount();
            byte[] malformed = data.clone();
            malformed[0]++;
            byte[] badLastFlag = data.clone();
            badLastFlag[data.length - 12] = (byte)0x80;
            for (byte[] bad : new byte[][]{malformed, badLastFlag, new byte[0], new byte[1],
                    java.util.Arrays.copyOf(data, data.length - 1),
                    java.util.Arrays.copyOf(data, data.length + 1)}) {
                assertThrows(java.io.IOException.class, () -> target.applyTile(tx, tz, bad));
                assertArrayEquals(original, target.encodeTile(tx, tz));
                assertEquals(present, target.presentCount());
                assertEquals(previous, target.contentFingerprint());
            }
            assertTrue(target.applyTile(tx, tz, data));
            assertArrayEquals(data, target.encodeTile(tx, tz));
            assertFalse(target.applyTile(tx, tz, data));
        }
    }

    @Test
    void networkAndDiskKeepTheirFixedWidthBigEndianRecords(@TempDir Path temp) throws Exception {
        var g = new RingGeometry(144, 1040);
        var atlas = new RingTerrainAtlas(g, HASH, 8);
        atlas.putCell(0, 0, -23, 0x010203, 5, 0x040506, 13, 0x820a);
        var bytes = new java.io.ByteArrayOutputStream();
        try (var legacy = new DataOutputStream(bytes)) {
            legacy.writeBoolean(true);
            legacy.writeShort(-23);
            legacy.writeInt(0x82010203);
            legacy.writeByte(0xd5);
            legacy.writeInt(0x0a040506);
        }
        var tile = atlas.encodeTile(0, 0);
        assertEquals(2 + 16 * 16 * 12, tile.length);
        assertArrayEquals(bytes.toByteArray(), java.util.Arrays.copyOfRange(tile, 2, 14));
        assertEquals(2 + 2 * 2 * 12, atlas.encodeTile(atlas.tileColumns() - 1, atlas.tileRows() - 1).length);
        // The last page is short. Exercise missing pages between both populated ends.
        atlas.putCell(atlas.columns() - 1, atlas.rows() - 1, 150, 0x123987);
        Path file = temp.resolve("sparse.gz");
        atlas.save(file);
        try (var stream = new java.util.zip.GZIPInputStream(Files.newInputStream(file))) {
            stream.skipNBytes(44);
            assertArrayEquals(bytes.toByteArray(), stream.readNBytes(12));
        }
        var restored = RingTerrainAtlas.load(file, g, HASH);
        assertEquals(atlas.contentFingerprint(), restored.contentFingerprint());
        assertEquals(2, restored.presentCount());
        assertEquals(atlas.populatedTiles(), restored.populatedTiles());
        assertEquals(150, restored.cellHeight(restored.columns() - 1, restored.rows() - 1));
    }
}
