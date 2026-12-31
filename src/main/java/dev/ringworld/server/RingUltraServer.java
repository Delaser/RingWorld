package dev.ringworld.server;

import dev.ringworld.net.RingUltraPayload;
import dev.ringworld.net.RingUltraRequest;
import dev.ringworld.world.RingCameraSpace;
import dev.ringworld.world.RingChunkFilter;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingUltraCoverage;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Server-thread subscriptions. Only detached, saved sections go to workers.
 * No generation tickets, no persisted second Atlas and no per-frame world reads. */
final class RingUltraServer {
    private static final Map<ServerLevel, RingUltraServer> ACTIVE = new IdentityHashMap<>();
    private static final ExecutorService READERS = Executors.newFixedThreadPool(2,
            new com.google.common.util.concurrent.ThreadFactoryBuilder().setDaemon(true)
                    .setNameFormat("RingWorld Ultra read-%d").build());
    private static final int MAX_CENTER_DISTANCE = 256;
    private static final int[] MISSING = new int[256];
    private final RingGeometry geometry;
    private final long hash;
    private final RingUltraStorage decoder;
    private final Map<UUID, Watch> watches = new HashMap<>();
    private final Set<ChunkPos> wanted = new HashSet<>();
    private final Map<ChunkPos, int[]> cached = new HashMap<>();
    private final Set<ChunkPos> dirty = new LinkedHashSet<>();
    private final Set<ChunkPos> queued = new LinkedHashSet<>();
    private final Map<ChunkPos, CompletableFuture<int[]>> reads = new LinkedHashMap<>();
    private boolean changed;

    private static final class Watch {
        final ServerPlayer player;
        final Set<ChunkPos> outgoing = new LinkedHashSet<>();
        final int session;
        int center = -1, sentCenter = -1;
        boolean remote;
        long expires;
        Watch(ServerPlayer player, int session) {
            this.player = player;
            this.session = session;
        }
    }

    private RingUltraServer(ServerLevel world, RingGeometry geometry, long hash) {
        this.geometry = geometry;
        this.hash = hash;
        decoder = new RingUltraStorage(world.getMinBuildHeight(), world.getHeight());
    }

    // A second view is valid only for the active eye inside its own server-granted window.
    private static boolean remoteView(ServerPlayer player, RingGeometry geometry, int center) {
        var eye = player.getCamera();
        return eye instanceof RingCameraSpace.Secondary secondary && eye != player
                && eye.level() == player.level() && eye.isAlive()
                && (Object) player.serverLevel().getChunkSource().chunkMap instanceof RingCameraSpace.Grants grants
                && tracksCamera(geometry, center, grants.ringworld$cameraGrant(player), eye.getX(), eye.chunkPosition());
    }

    static boolean tracksCamera(RingGeometry geometry, int center, RingChunkFilter granted, double eyeX, ChunkPos eye) {
        return granted != null && !granted.toroidal()
                && granted.circumferenceChunks() == geometry.circumferenceChunks()
                && granted.contains(eye.x, eye.z, true)
                && Math.abs(geometry.shortestCircumferenceDelta(eyeX, center)) <= MAX_CENTER_DISTANCE;
    }

    static void request(ServerPlayer player, RingUltraRequest request) {
        ServerLevel world = player.level().getServer().getLevel(Level.OVERWORLD);
        if (world == null || world != player.level()) return;
        var active = ACTIVE.get(world);
        if (request.center() == -1) {
            if (active != null) {
                Watch w = active.watches.get(player.getUUID());
                if (w != null && w.session == request.session()) active.remove(player);
            }
            return;
        }
        boolean remote;
        try {
            var atlas = RingAtlasPregenerationService.atlas(world);
            var g = atlas.geometry();
            if (request.worldHash() != atlas.worldHash() || atlas.sampleStep() != 1
                    || !RingUltraCoverage.supported(g) || !atlas.isComplete()
                    || request.center() < 0 || request.center() >= g.circumferenceBlocks()
                    || request.center() % RingUltraCoverage.SNAP != 0) return;
            remote = Math.abs(g.shortestCircumferenceDelta(player.getX(), request.center())) > MAX_CENTER_DISTANCE;
            if (remote && !remoteView(player, g, request.center())) return;
            if (active == null || active.hash != atlas.worldHash()) {
                active = new RingUltraServer(world, g, atlas.worldHash());
                ACTIVE.put(world, active);
            }
        } catch (IllegalStateException unavailable) { return; }
        var watch = active.watches.get(player.getUUID());
        if (watch == null || watch.session != request.session() || watch.player != player) {
            watch = new Watch(player, request.session());
            active.watches.put(player.getUUID(), watch);
        }
        if (watch.center != request.center()) {
            watch.center = request.center();
            active.changed = true;
        }
        watch.remote = remote;
        watch.expires = world.getGameTime() + 300;
    }

    private void recenter(Watch w, int old) {
        w.outgoing.removeIf(p -> !contains(w.center, p));
        visit(w.center, p -> {
            if (cached.containsKey(p) && (old < 0 || !contains(old, p))) w.outgoing.add(p);
        });
    }

    private boolean contains(int center, ChunkPos p) {
        return RingUltraCoverage.contains(geometry, center, p.x, p.z);
    }

    private void visit(int center, java.util.function.Consumer<ChunkPos> action) {
        int r = RingUltraCoverage.radius(geometry) / 16;
        for (int d = 0; d < 2 * r; d++) {
            int x = Math.floorMod(center / 16 + (d % 2 == 0 ? d / 2 : -(d + 1) / 2),
                    geometry.circumferenceChunks());
            for (int z = geometry.minChunkZ(); z <= geometry.maxChunkZ(); z++) action.accept(new ChunkPos(x, z));
        }
    }

    static void invalidate(ServerLevel world, int x, int z) {
        var active = ACTIVE.get(world);
        if (active == null) return;
        ChunkPos p = new ChunkPos(x, z);
        if (!active.wanted.contains(p)) return;
        // A load or edit wins even if a detached read is about to finish.
        active.dirty.add(p);
    }

    /** The last edit and eviction can happen in the same tick. The save
     * callback still owns the live section even after holder demotion. */
    static void beforeSave(ServerLevel world, net.minecraft.world.level.chunk.LevelChunk chunk) {
        var a = ACTIVE.get(world);
        if (a == null) return;
        var pos = chunk.getPos();
        if (!a.dirty.remove(pos)) return;
        var pending = a.reads.remove(pos);
        if (pending != null) pending.cancel(false);
        a.queued.remove(pos);
        a.publish(pos, new RingUltraSampler(chunk).capture());
    }

    static void disconnect(ServerPlayer player) {
        for (var active : ACTIVE.values()) active.remove(player);
    }

    private void remove(ServerPlayer player) {
        var w = watches.get(player.getUUID());
        if (w != null && w.player == player) {
            watches.remove(player.getUUID());
            changed = true;
        }
    }

    static void unload(ServerLevel world) { ACTIVE.remove(world); }

    static void tick(ServerLevel world, RingTerrainAtlasServer.PayloadTransport transport) {
        var a = ACTIVE.get(world);
        if (a == null) return;
        a.changed |= a.watches.values().removeIf(w -> w.player.level() != world
                || w.player.isRemoved() || world.getGameTime() > w.expires
                || (w.remote && !remoteView(w.player, a.geometry, w.center)));
        if (a.watches.isEmpty()) { unload(world); return; }
        if (a.changed) {
            a.changed = false;
            a.wanted.clear();
            a.queued.clear();
            // Coalesce multiple moves before the tick into a single bounded window.
            for (Watch w : a.watches.values()) {
                if (w.center != w.sentCenter) {
                    a.recenter(w, w.sentCenter);
                    w.sentCenter = w.center;
                }
                a.visit(w.center, p -> {
                    if (a.wanted.add(p) && !a.cached.containsKey(p) && !a.reads.containsKey(p)) a.queued.add(p);
                });
            }
            a.cached.keySet().retainAll(a.wanted);
            a.dirty.retainAll(a.wanted);
        }
        a.capture(world);
        for (Watch w : a.watches.values()) {
            for (int i = 0; i < 2 && !w.outgoing.isEmpty(); i++) {
                var out = new RingUltraPayload.Writer();
                var it = w.outgoing.iterator();
                while (it.hasNext() && !out.full()) {
                    ChunkPos p = it.next();
                    it.remove();
                    int[] sample = a.cached.get(p);
                    if (sample != null) out.add(p.x, p.z, sample);
                }
                if (!out.empty()) transport.send(w.player, out.encode(a.hash, w.session));
            }
        }
    }

    private void capture(ServerLevel world) {
        var source = world.getChunkSource();
        var it = reads.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            var future = entry.getValue();
            if (!future.isDone()) continue;
            var p = entry.getKey();
            it.remove();
            if (wanted.contains(p) && !dirty.contains(p)) {
                if (RingAtlasPregenerationService.residentEditedChunk(world, p.x, p.z) != null) dirty.add(p);
                else publish(p, future.getNow(MISSING));
            }
        }
        long deadline = System.nanoTime() + 2_000_000L;
        for (int i = 0; i < 128 && (!dirty.isEmpty() || !queued.isEmpty()); i++) {
            if (i > 0 && System.nanoTime() > deadline) break;
            if (dirty.isEmpty() && reads.size() >= 128) break;
            var pending = (dirty.isEmpty() ? queued : dirty).iterator();
            var p = pending.next();
            pending.remove();
            queued.remove(p);
            var live = RingAtlasPregenerationService.residentEditedChunk(world, p.x, p.z);
            var prior = reads.remove(p);
            if (prior != null) prior.cancel(false);
            if (live != null) publish(p, new RingUltraSampler(live).capture());
            else if (reads.size() >= 128) queued.add(p);
            else {
                var reader = decoder;
                reads.put(p, source.chunkMap.read(p).thenApplyAsync(tag ->
                        tag.map(nbt -> reader.read(p, nbt))
                                .orElse(MISSING), READERS).exceptionally(failure -> MISSING));
            }
        }
    }

    private void publish(ChunkPos p, int[] sample) {
        if (Arrays.equals(cached.put(p, sample), sample)) return;
        for (var w : watches.values()) if (contains(w.center, p)) w.outgoing.add(p);
    }
}
