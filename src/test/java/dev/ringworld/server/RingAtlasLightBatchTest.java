package dev.ringworld.server;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingAtlasLightBatchTest {
    @Test void delayedOwnerSeesDistinctColumnsFromEachPublishedMap() {
        var tasks = new ArrayDeque<Runnable>();
        var seen = new ArrayList<String>();
        var batch = new RingAtlasLightBatch(tasks::add, () -> true, (x, z) -> seen.add(x + "," + z));
        batch.publish();
        assertTrue(tasks.isEmpty());
        batch.add(127, -4);
        batch.add(0, 3);
        batch.add(127, -4);
        batch.publish();
        batch.add(127, -4);
        batch.add(-1, -3);
        batch.publish();
        assertTrue(seen.isEmpty());
        assertEquals(2, tasks.size());
        tasks.remove().run();
        assertEquals(List.of("127,-4", "0,3"), seen);
        tasks.remove().run();
        assertEquals(List.of("127,-4", "0,3", "127,-4", "-1,-3"), seen);
    }

    @Test void queuedAndInlineLightPublicationsCannotEnterAStoppedAtlas() {
        var running = new java.util.concurrent.atomic.AtomicBoolean(true);
        var tasks = new ArrayDeque<Runnable>();
        var seen = new ArrayList<Integer>();
        var batch = new RingAtlasLightBatch(task -> {
            if (running.get()) tasks.add(task);
            else task.run();
        }, running::get, (x, z) -> seen.add(x));
        batch.add(1, 0);
        batch.publish();
        running.set(false);
        tasks.remove().run();
        batch.add(2, 0);
        batch.publish();
        assertTrue(seen.isEmpty());
    }

    @Test void immediateOwnerCanReceiveLaterUpdatesToTheSameColumn() {
        var seen = new ArrayList<Integer>();
        var batch = new RingAtlasLightBatch(Runnable::run, () -> true, (x, z) -> seen.add(z));
        for (int i = 0; i < 2; i++) {
            for (int section = 0; section < 24; section++) batch.add(3, -1);
            batch.publish();
            batch.publish();
        }
        assertEquals(List.of(-1, -1), seen);
    }
}
