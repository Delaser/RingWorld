package dev.ringworld.server;

/** Idle measurements belong to the server whose task loop actually parks. */
public interface RingServerIdleObserver {
    void ringworld$enterIdle();
    void ringworld$leaveIdle();
}
