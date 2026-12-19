package dev.ringworld.server;

import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import net.minecraft.util.thread.TaskScheduler;

/** Keep periodic entity decoding on the level owner during shutdown. */
public final class RingEntityReadExecutor {
    private RingEntityReadExecutor() {}

    public static <T extends Runnable> Executor guard(Executor supplied, TaskScheduler<T> server,
                                                      BooleanSupplier onOwner, BooleanSupplier periodic) {
        if (supplied != server) return supplied;
        return task -> {
            if (onOwner.getAsBoolean() || !periodic.getAsBoolean()) {
                supplied.execute(task);
                return;
            }
            // MinecraftServer.execute switches to inline dispatch during stop.
            // A worker racing the server there can corrupt its task depth and stall
            // shutdown. Keep the normal off-thread queue path even across that
            // transition. EntityStorage.flush also drains the same consecutive
            // executor on the owner after joining disk reads.
            server.schedule(server.wrapRunnable(task));
        };
    }
}
