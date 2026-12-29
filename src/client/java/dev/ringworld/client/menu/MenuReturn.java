package dev.ringworld.client.menu;

/** A brief detour into Options can resume the same flight. Render thread only. */
final class MenuReturn {
    private static final long HOLD_NS = 20_000_000_000L;
    private boolean paused;
    private long leftAt;

    void pause(long now) {
        paused = true;
        leftAt = now;
    }

    boolean expired(long now) {
        return paused && now - leftAt >= HOLD_NS;
    }

    void clear() {
        paused = false;
    }

    static boolean selected(boolean keyboard, boolean focused, boolean hovered) {
        return keyboard ? focused : hovered;
    }
}
