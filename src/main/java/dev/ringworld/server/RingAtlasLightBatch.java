package dev.ringworld.server;

import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;

/** One lighting writer hands off distinct column coordinates after each publication. */
public final class RingAtlasLightBatch {
    @FunctionalInterface
    public interface ColumnConsumer {
        void accept(int x, int z);
    }

    private final Executor owner;
    private final BooleanSupplier running;
    private final ColumnConsumer consumer;
    private LongLinkedOpenHashSet columns;

    public RingAtlasLightBatch(Executor owner, BooleanSupplier running, ColumnConsumer consumer) {
        this.owner = owner;
        this.running = running;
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
            // Once the server stops accepting tasks its executor can run inline on
            // the lighting worker. Never enter the server-owned Atlas from there.
            if (!running.getAsBoolean()) return;
            var iterator = batch.iterator();
            while (iterator.hasNext()) {
                long key = iterator.nextLong();
                consumer.accept((int) key, (int) (key >>> 32));
            }
        });
    }
}
