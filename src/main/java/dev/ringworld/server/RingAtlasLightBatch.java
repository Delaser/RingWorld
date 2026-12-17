package dev.ringworld.server;

import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import java.util.ArrayDeque;
import java.util.concurrent.Executor;

/** One lighting writer hands off distinct column coordinates after each publication. */
public final class RingAtlasLightBatch {
    public interface Owner {
        Mailbox ringworld$lightMailbox();
    }

    /**
     * A stopping server may execute submitted tasks inline on the lighting thread.
     * Only the level owner drains this mailbox, including the last published batch
     * before its Atlas checkpoint. No task runs under the producer lock.
     */
    public static final class Mailbox implements Executor {
        private ArrayDeque<Runnable> pending;
        private boolean open;

        public synchronized void open() { open = true; }

        @Override public synchronized void execute(Runnable task) {
            if (!open) return;
            if (pending == null) pending = new ArrayDeque<>();
            pending.addLast(task);
        }

        public void drain(boolean close) {
            ArrayDeque<Runnable> ready;
            synchronized (this) {
                if (close) open = false;
                ready = pending;
                pending = null;
            }
            if (ready != null) ready.forEach(Runnable::run);
        }
    }

    @FunctionalInterface
    public interface ColumnConsumer {
        void accept(int x, int z);
    }

    private final Executor owner;
    private final ColumnConsumer consumer;
    private LongLinkedOpenHashSet columns;

    public RingAtlasLightBatch(Executor owner, ColumnConsumer consumer) {
        this.owner = owner;
        this.consumer = consumer;
    }

    public void add(int x, int z) {
        if (columns == null) columns = new LongLinkedOpenHashSet();
        columns.add((x & 0xffffffffL) | ((long) z << 32));
    }

    public void publish() {
        var batch = columns;
        if (batch == null) return;
        // Transfer ownership before dispatch, including when the executor runs inline.
        columns = null;
        owner.execute(() -> {
            var iterator = batch.iterator();
            while (iterator.hasNext()) {
                long key = iterator.nextLong();
                consumer.accept((int) key, (int) (key >>> 32));
            }
        });
    }
}
