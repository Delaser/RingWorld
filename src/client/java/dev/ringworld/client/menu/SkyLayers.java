package dev.ringworld.client.menu;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;

/** Pure CPU work during mod bootstrap. Texture and pipeline access waits for the title thread. */
enum SkyLayers {
    NEBULA("nebula"), DISTANT("distant"), NEAR("near");

    final String name;
    private final AtomicReference<CompletableFuture<int[]>> pending = new AtomicReference<>();

    SkyLayers(String name) { this.name = name; }

    static void preload(Executor worker) {
        for (var layer : values()) {
            layer.pending.set(CompletableFuture.supplyAsync(() -> SkyPixels.pixels(layer.ordinal()), worker));
        }
    }

    static void discard() {
        for (var layer : values()) {
            var future = layer.pending.getAndSet(null);
            if (future != null) future.cancel(false);
        }
    }

    int[] pixels() {
        var future = pending.getAndSet(null);
        return future != null ? future.join() : SkyPixels.pixels(ordinal());
    }
}
