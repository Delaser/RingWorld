package dev.ringworld.server;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingAtlasLightBatchTest {
    @Test void shutdownNeverDispatchesOnThePublisherAndLateWorkCannotLeakAcrossReload() throws Exception {
        var mailbox = new RingAtlasLightBatch.Mailbox();
        var seen = new ArrayList<Thread>();
        var batch = new RingAtlasLightBatch(mailbox, (x, z) -> seen.add(Thread.currentThread()));
        mailbox.open();
        var writer = new Thread(() -> {
            batch.add(127, 0);
            batch.add(127, 0);
            batch.publish();
        });
        writer.start();
        writer.join();
        assertTrue(seen.isEmpty());
        mailbox.drain(true);
        assertEquals(List.of(Thread.currentThread()), seen);
        batch.add(0, 0);
        batch.publish();
        mailbox.open();
        mailbox.drain(false);
        assertEquals(1, seen.size());
        batch.add(0, 0);
        batch.publish();
        mailbox.drain(false);
        assertEquals(2, seen.size());
    }

    @Test void closeCutsOffNewPublicationsBeforeRunningTheLastAcceptedBatch() {
        var mailbox = new RingAtlasLightBatch.Mailbox();
        var seen = new ArrayList<Integer>();
        mailbox.open();
        mailbox.execute(() -> {
            assertFalse(Thread.holdsLock(mailbox));
            seen.add(1);
            mailbox.execute(() -> seen.add(3));
        });
        mailbox.execute(() -> seen.add(2));
        mailbox.drain(true);
        assertEquals(List.of(1, 2), seen);
        mailbox.open();
        mailbox.drain(false);
        assertEquals(List.of(1, 2), seen);
    }

    @Test void delayedOwnerSeesDistinctColumnsFromEachPublishedMap() {
        var tasks = new ArrayDeque<Runnable>();
        var seen = new ArrayList<String>();
        var batch = new RingAtlasLightBatch(tasks::add, (x, z) -> seen.add(x + "," + z));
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

    @Test void immediateOwnerCanReceiveLaterUpdatesToTheSameColumn() {
        var seen = new ArrayList<Integer>();
        var batch = new RingAtlasLightBatch(Runnable::run, (x, z) -> seen.add(z));
        for (int i = 0; i < 2; i++) {
            for (int section = 0; section < 24; section++) batch.add(3, -1);
            batch.publish();
            batch.publish();
        }
        assertEquals(List.of(-1, -1), seen);
    }
}
