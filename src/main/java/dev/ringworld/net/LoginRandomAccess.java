package dev.ringworld.net;

import net.minecraft.util.RandomSource;

/** Serialize only the vanilla draw. No connection or listener work runs while holding this lock. */
public final class LoginRandomAccess {
    private LoginRandomAccess() {}

    public static int next(RandomSource source) {
        synchronized (source) {
            return source.nextInt();
        }
    }
}
