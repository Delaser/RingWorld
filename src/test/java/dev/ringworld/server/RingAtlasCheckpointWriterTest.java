package dev.ringworld.server;

import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTerrainAtlas;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.*;

class RingAtlasCheckpointWriterTest {
    private final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
    private final RingGeometry geometry = new RingGeometry(128, 2048);
    private final RingTerrainAtlas atlas = new RingTerrainAtlas(geometry, 17);

    private void prepare(RingAtlasCheckpointWriter writer) {
        while (writer.preparing()) {
            if (!tasks.isEmpty()) tasks.remove().run();
            writer.advance(atlas);
        }
    }

    @Test void repairsEditsToCopiedSlicesBeforePublishingCoherentMetadata(@TempDir Path directory)
            throws Exception {
        Path file = directory.resolve("atlas.gz");
        var writer = new RingAtlasCheckpointWriter(file, true, tasks::add);
        atlas.putCell(0, 0, 70, 0x112233);
        writer.request(atlas, false);
        tasks.remove().run(); // Allocate privately on the worker.
        writer.advance(atlas, 0); // Exactly one bounded slice.
        assertTrue(tasks.isEmpty());
        atlas.putCell(0, 0, 90, 0x445566);
        writer.changedCell(0, 0, atlas.columns());
        atlas.putCell(1, 0, 85, 0x123456);
        writer.changedCell(1, 0, atlas.columns());
        atlas.advanceRevision();
        writer.markDirty();
        while (tasks.isEmpty()) writer.advance(atlas, 0);
        tasks.remove().run();
        writer.poll();
        assertFalse(writer.dirty());
        var saved = RingTerrainAtlas.load(file, geometry, 17);
        assertEquals(90, saved.cellHeight(0, 0));
        assertEquals(85, saved.cellHeight(1, 0));
        assertEquals(atlas.presentCount(), saved.presentCount());
        assertEquals(atlas.revision(), saved.revision());
        writer.close();
    }

    @Test void capturesOneSnapshotAndKeepsNewMutationsDirty(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("atlas.gz");
        var writer = new RingAtlasCheckpointWriter(file, false, tasks::add);
        assertNull(writer.request(atlas, false));
        atlas.putCell(0, 0, 70, 0x112233);
        writer.markDirty();
        var first = writer.request(atlas, false);
        assertFalse(Files.exists(file));
        prepare(writer);
        atlas.putCell(0, 0, 80, 0x445566);
        writer.markDirty();
        assertNull(writer.request(atlas, false));
        assertEquals(1, tasks.size());
        tasks.remove().run();
        assertTrue(first.isDone());
        assertEquals(1, writer.poll().generation());
        assertTrue(writer.dirty());
        assertEquals(70, RingTerrainAtlas.load(file, geometry, 17).cellHeight(0, 0));
        writer.request(atlas, false);
        assertTrue(tasks.isEmpty(), "reuse the completed buffer without another large allocation");
        prepare(writer);
        tasks.remove().run();
        writer.poll();
        assertFalse(writer.dirty());
        assertEquals(80, RingTerrainAtlas.load(file, geometry, 17).cellHeight(0, 0));
        writer.close();
    }

    @Test void repeatedEditsDuringCopyMatchAnEntireDirectCheckpoint(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("atlas.gz");
        var writer = new RingAtlasCheckpointWriter(file, true, tasks::add);
        writer.request(atlas, false);
        tasks.remove().run();
        for (int tick = 0; tick < 16; tick++) {
            writer.advance(atlas, 0);
            int column = tick * 3;
            atlas.putCell(column, 0, 70 + tick, 0x123400 + tick, tick & 15, 0x654300 + tick, tick & 15);
            writer.changedCell(column, 0, atlas.columns());
            atlas.advanceRevision();
            writer.markDirty();
        }
        while (tasks.isEmpty()) writer.advance(atlas, 0);
        tasks.remove().run();
        writer.poll();
        Path reference = directory.resolve("reference.gz");
        atlas.save(reference);
        assertArrayEquals(Files.readAllBytes(reference), Files.readAllBytes(file));
        writer.close();
    }

    @Test void failureRetainsDirtyStateAndRetryWorks(@TempDir Path directory) throws Exception {
        Path obstruction = directory.resolve("blocked");
        Files.writeString(obstruction, "file");
        var writer = new RingAtlasCheckpointWriter(obstruction.resolve("atlas.gz"), true, tasks::add);
        writer.request(atlas, false);
        prepare(writer);
        tasks.remove().run();
        assertThrows(CompletionException.class, writer::poll);
        assertFalse(writer.busy());
        assertTrue(writer.dirty());
        Files.delete(obstruction);
        writer.request(atlas, false);
        prepare(writer);
        tasks.remove().run();
        writer.poll();
        assertFalse(writer.dirty());
        writer.close();
    }

    @Test void verificationRejectsIncompleteSnapshot(@TempDir Path directory) {
        var writer = new RingAtlasCheckpointWriter(directory.resolve("atlas.gz"), true, tasks::add);
        var future = writer.request(atlas, true);
        prepare(writer);
        tasks.remove().run();
        assertTrue(future.isCompletedExceptionally());
        assertThrows(CompletionException.class, writer::poll);
        assertTrue(writer.dirty());
        writer.close();
    }

    @Test void teardownCanPollAndRetryAfterTheDiskRecovers(@TempDir Path directory) throws Exception {
        Path parent = Files.createFile(directory.resolve("data"));
        Path file = parent.resolve("atlas.gz");
        var writer = new RingAtlasCheckpointWriter(file, true, Runnable::run);
        writer.request(atlas, false);
        writer.awaitActive(atlas);
        Files.delete(parent);
        assertThrows(CompletionException.class, writer::poll);
        writer.request(atlas, false);
        writer.awaitActive(atlas);
        writer.poll();
        writer.close();
        assertTrue(Files.isRegularFile(file));
        assertFalse(writer.dirty());
    }

    @Test void finalDrainNeedsNoOwnerThreadCallbacks(@TempDir Path directory) throws Exception {
        var writer = new RingAtlasCheckpointWriter(directory.resolve("atlas.gz"), true);
        writer.request(atlas, false);
        writer.awaitActive(atlas);
        writer.poll();
        assertFalse(writer.dirty());
        writer.close();
        assertEquals(17, RingTerrainAtlas.load(directory.resolve("atlas.gz"), geometry, 17).worldHash());
    }

    @Test void completeGridFreezesAtRequestAndLaterEditsSurviveTheNextSave(@TempDir Path directory)
            throws Exception {
        Path file = directory.resolve("atlas.gz");
        var writer = new RingAtlasCheckpointWriter(file, true, tasks::add);
        for (int z = 0; z < atlas.rows(); z++) for (int x = 0; x < atlas.columns(); x++) {
            atlas.putCell(x, z, 70, 0x123456, 6, 0x654321, 3);
        }
        atlas.advanceRevision();
        Path expected = directory.resolve("before.gz");
        atlas.save(expected);
        var first = writer.request(atlas, false);
        assertFalse(writer.preparing());
        assertFalse(first.isDone());
        assertEquals(1, tasks.size());
        atlas.putCell(1023, 0, 98, 0x554433);
        atlas.invalidateCell(1024, 0);
        atlas.advanceRevision();
        writer.markDirty();
        assertNull(writer.request(atlas, false));
        tasks.remove().run();
        assertEquals(1, writer.poll().revision());
        assertTrue(writer.dirty());
        assertArrayEquals(Files.readAllBytes(expected), Files.readAllBytes(file));

        writer.request(atlas, false);
        assertTrue(writer.preparing());
        prepare(writer);
        tasks.remove().run();
        writer.poll();
        assertFalse(writer.dirty());
        var reopened = RingTerrainAtlas.load(file, geometry, 17);
        assertEquals(98, reopened.cellHeight(1023, 0));
        assertFalse(reopened.hasCell(1024, 0));
        assertEquals(atlas.contentFingerprint(), reopened.contentFingerprint());
        assertEquals(atlas.revision(), reopened.revision());

        atlas.putCell(1024, 0, 52, 0x443322);
        atlas.advanceRevision();
        writer.markDirty();
        writer.request(atlas, true);
        assertFalse(writer.preparing());
        tasks.remove().run();
        writer.poll();
        assertEquals(atlas.contentFingerprint(), RingTerrainAtlas.load(file, geometry, 17).contentFingerprint());
        writer.close();
    }

    @Test void completeGridSubmissionFailureLeavesTheGenerationDirty(@TempDir Path directory) throws Exception {
        var grid = new RingTerrainAtlas(geometry, 17);
        for (int z = 0; z < grid.rows(); z++) for (int x = 0; x < grid.columns(); x++) {
            grid.putCell(x, z, 70, 0x123456);
        }
        var writer = new RingAtlasCheckpointWriter(directory.resolve("rejected.gz"), true,
                new java.util.concurrent.Executor() {
                    private boolean reject = true;
                    @Override public void execute(Runnable task) {
                        if (reject) {
                            reject = false;
                            throw new java.util.concurrent.RejectedExecutionException();
                        }
                        tasks.add(task);
                    }
                });
        assertTrue(writer.request(grid, false).isCompletedExceptionally());
        assertThrows(CompletionException.class, writer::poll);
        assertFalse(writer.busy());
        assertTrue(writer.dirty());
        grid.putCell(3, 5, 95, 0xabcdef);
        grid.advanceRevision();
        writer.markDirty();
        writer.request(grid, true);
        tasks.remove().run();
        assertEquals(grid.revision(), writer.poll().revision());
        assertFalse(writer.dirty());
        var saved = RingTerrainAtlas.load(directory.resolve("rejected.gz"), geometry, 17);
        assertEquals(grid.contentFingerprint(), saved.contentFingerprint());
        assertEquals(95, saved.cellHeight(3, 5));
        writer.close();
    }

    @Test void completeCoarseGridStillUsesBoundedSlices(@TempDir Path directory) {
        var grid = new RingTerrainAtlas(geometry, 17, 2);
        for (int z = 0; z < grid.rows(); z++) for (int x = 0; x < grid.columns(); x++) {
            grid.putCell(x, z, 70, 0x123456);
        }
        var writer = new RingAtlasCheckpointWriter(directory.resolve("coarse.gz"), true, tasks::add);
        writer.request(grid, false);
        assertTrue(writer.preparing());
        tasks.remove().run();
        writer.advance(grid, 0);
        assertTrue(writer.preparing());
        while (writer.preparing()) writer.advance(grid);
        tasks.remove().run();
        assertEquals(grid.presentCount(), writer.poll().cells());
        assertFalse(writer.dirty());
        writer.close();
    }

    @Test void verifiedCompletionUsesCapturedStateAndRequiresWorker(@TempDir Path directory) {
        for (int z = 0; z < atlas.rows(); z++) for (int x = 0; x < atlas.columns(); x++) {
            atlas.putCell(x, z, 70, 0x123456);
        }
        var writer = new RingAtlasCheckpointWriter(directory.resolve("atlas.gz"), true, tasks::add);
        var future = writer.request(atlas, true);
        assertFalse(future.isDone());
        assertThrows(IllegalStateException.class, writer::close);
        prepare(writer);
        atlas.putCell(0, 0, 90, 0x654321);
        writer.markDirty();
        tasks.remove().run();
        assertEquals(atlas.cellCount(), future.join().cells());
        assertTrue(future.join().verificationNanos() > 0);
        writer.poll();
        assertTrue(writer.dirty());
        writer.close();
    }
}
