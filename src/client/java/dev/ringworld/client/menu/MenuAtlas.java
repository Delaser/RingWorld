package dev.ringworld.client.menu;

import dev.ringworld.RingWorldMod;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** Title-only preview. Never asks a save, Atlas owner or world generator for terrain. */
final class MenuAtlas {
    private static final int WORKERS = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
    private static final long FRAME_NS = Math.round(1e9 / 60);
    private static final ThreadPoolExecutor LOADER = pool(1, "RingWorld title loader");
    private static final ThreadPoolExecutor RENDER = pool(WORKERS, "RingWorld title frame");
    private static MenuGraphics texture;
    private static final ArrayDeque<Slot> FRAMES = new ArrayDeque<>();
    private static CompletableFuture<Globe> world;
    private static boolean warmed; // Accessed only by the serial loader.
    private static boolean failed;
    private static volatile int generation;
    private static final MenuReturn RETURN = new MenuReturn();
    private static long next;
    private static Frame current;
    private static final Camera OPENING = RingFlight.opening();

    private record Frame(Camera camera, int width, int height) {}

    private static final class Slot {
        final int[] pixels = new int[Globe.W * Globe.H];
        long index;
        CompletableFuture<Frame> result;
    }

    private static ThreadPoolExecutor pool(int size, String name) {
        var pool = new ThreadPoolExecutor(size, size, 15, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
                task -> {
                    Thread thread = new Thread(task, name);
                    thread.setDaemon(true);
                    return thread;
                });
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }

    // Load during the splash. A direct world login can bypass the title entirely.
    static void preload() {
        SkyLayers.preload(RENDER);
        world = load();
    }

    static void discardPreload() {
        if (world != null) release();
    }

    private static CompletableFuture<Globe> load() {
        return CompletableFuture.supplyAsync(() -> {
            try {
                Globe globe = new Globe(RENDER);
                if (!warmed) {
                    globe.prime(Globe.Viewport.fit(534, 300));
                    warmed = true;
                }
                globe.reserveBlends(WORKERS);
                return globe;
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }, LOADER);
    }

    static void pauseForOptions() {
        // Keep only already scheduled CPU work. No new frames are queued on a child screen.
        if (texture != null) texture.close();
        texture = null;
        current = null;
        next = System.nanoTime();
        RETURN.pause(next);
    }

    static void expirePause() {
        if (RETURN.expired(System.nanoTime())) release();
    }

    static void release() {
        RETURN.clear();
        generation++;
        SkyLayers.discard();
        if (world != null) world.cancel(false);
        world = null;
        FRAMES.clear();
        if (texture != null) texture.close();
        texture = null;
        current = null;
        failed = false;
        next = 0;
    }

    private static void schedule(Globe globe, Slot slot, int width, int height, long last) {
        // Respect the game's own idle cap. Keep motion in real seconds at lower frame limits.
        int cap = 60; // Vanilla caps the title at 60 while there is no level.
        long tail = FRAMES.isEmpty() ? last : FRAMES.getLast().index;
        slot.index = tail < 0 ? 0 : tail + Math.max(1, Math.round(60f / Math.max(1, cap)));
        int version = generation;
        slot.result = CompletableFuture.supplyAsync(() -> {
            if (version != generation) return null;
            Camera pose = globe.track(Camera.auto(slot.index / 60.0));
            int[] pixels = slot.pixels;
            globe.paint(pixels, pose, Globe.Viewport.fit(width, height));
            // Java ARGB to NativeImage ABGR. Keep the render thread free for the upload.
            for (int i = 0; i < pixels.length; i++) {
                int c = pixels[i];
                pixels[i] = (c & 0xff00ff00) | ((c & 255) << 16) | ((c >> 16) & 255);
            }
            return new Frame(pose, width, height);
        }, RENDER);
        FRAMES.addLast(slot);
    }

    static void enter(int width, int height) {
        expirePause();
        RETURN.clear();
        SkyTexture.install();
        update(width, height, false);
    }

    static void prepare(int width, int height) {
        update(width, height, true);
    }

    private static void update(int width, int height, boolean present) {
        if (failed) return;
        try {
            if (world == null) world = load();
            if (!world.isDone()) return;
            Globe globe = world.join();
            while (FRAMES.size() < 2 * WORKERS) schedule(globe, new Slot(), width, height, -1);
            if (!present) return;
            // Publish in presentation order. Never wait for a worker or rush through a backlog.
            Slot first = FRAMES.getFirst();
            long now = System.nanoTime();
            if (!first.result.isDone() || now < next - 7_000_000L) return;
            Frame done = first.result.join();
            if (texture == null) texture = new MenuGraphics();
            texture.upload(first.pixels);
            current = done;
            next = Math.max(next, now - 7_000_000L) + FRAME_NS;
            FRAMES.removeFirst();
            schedule(globe, first, width, height, first.index);
        } catch (RuntimeException e) {
            release();
            failed = true;
            RingWorldMod.LOGGER.warn("RingWorld title preview unavailable, using still image", e);
        }
    }

    static boolean opening() { return current == null; }
    static Camera camera() { return opening() ? OPENING : current.camera; }

    static void draw(GuiGraphics graphics, int width, int height) {
        if (opening()) {
            Orbit.opening(graphics, width, height);
            return;
        }
        // While resizing the window, fit outstanding frames without stretching the ring.
        float fit = Orbit.scale(width, height) / Orbit.scale(current.width, current.height);
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(width * .5f, height * .5f, 0);
        pose.scale(fit * current.width / Globe.W, fit * current.height / Globe.H, 1);
        pose.translate(-Globe.W * .5f, -Globe.H * .5f, 0);
        texture.draw(graphics);
        pose.popPose();
    }
}
