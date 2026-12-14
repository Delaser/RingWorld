package dev.ringworld.client;

/** Render-thread schedule for snapshots of the client Atlas cache. */
final class RingAtlasCachePolicy {
    private static final long QUIET_MILLIS = 10_000L;
    private boolean waitingForCommit;
    private boolean dirty;
    private long lastSave;

    void reset(boolean downloadingCompleteAtlas) {
        waitingForCommit = downloadingCompleteAtlas;
        dirty = false;
        lastSave = 0L;
    }

    boolean idle() { return !waitingForCommit && !dirty; }
    boolean waitingForCommit() { return waitingForCommit; }

    void markDirty() { dirty = true; }

    /** The first ordered commit can legitimately carry the initial revision zero. */
    void committed() {
        waitingForCommit = false;
        dirty = true;
    }

    boolean due(boolean force, boolean complete, long now, long lastChange) {
        // A prefix cannot match the complete server fingerprint. Even disconnect
        // must not replace a usable disk cache with this unfinished transfer.
        if (!dirty || waitingForCommit) return false;
        return force || (now - lastSave >= QUIET_MILLIS
                && (!complete || now - lastChange >= QUIET_MILLIS));
    }

    void submitted(long now) {
        dirty = false;
        lastSave = now;
    }
}
