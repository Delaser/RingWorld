package dev.ringworld.server;

import dev.ringworld.world.AtlasPregenerationState;

/** Pure scheduling gate shared by the server-thread service and regression tests. */
final class RingAtlasPregenerationSchedulingPolicy {
    private RingAtlasPregenerationSchedulingPolicy() { }

    static boolean maySchedule(AtlasPregenerationState state) {
        return state == AtlasPregenerationState.RUNNING;
    }

    /** Keep existing bounded requests only while the same job wants more terrain. */
    static boolean mayHoldForStorage(AtlasPregenerationState state, boolean stopping, boolean complete) {
        return maySchedule(state) && !stopping && !complete;
    }
}
