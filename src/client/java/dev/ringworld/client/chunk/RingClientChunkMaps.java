package dev.ringworld.client.chunk;

import dev.ringworld.RingWorldMod;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Modifier;
import net.minecraft.client.multiplayer.ClientChunkCache;
import org.jetbrains.annotations.Nullable;

/** Read the storage currently installed on the player's chunk cache. */
public final class RingClientChunkMaps {
    private static volatile MethodHandle getter;

    private RingClientChunkMaps() { }

    // Auxiliary views can construct additional Storage objects with the same
    // owner, including after a view-distance change. Construction order cannot
    // identify the player's map. Bind once and read the actual volatile field.
    public static synchronized void bind(MethodHandles.Lookup storage) {
        if (getter != null) return;
        var signature = MethodType.methodType(RingClientChunkMapAccess.class, ClientChunkCache.class);
        try {
            getter = resolve(ClientChunkCache.class, storage).asType(signature);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            RingWorldMod.LOGGER.warn("Cannot identify the active client chunk storage. Chart shifts disabled.", unavailable);
            getter = MethodHandles.empty(signature);
        }
    }

    // The lookup originates in the merged Storage class, in the game's own
    // module. Match its exact type across official and intermediary mappings.
    static MethodHandle resolve(Class<?> owner, MethodHandles.Lookup storage) throws ReflectiveOperationException {
        MethodHandle read = null;
        for (var field : owner.getDeclaredFields()) {
            int modifiers = field.getModifiers();
            if (field.getType() != storage.lookupClass() || Modifier.isStatic(modifiers)
                    || !Modifier.isVolatile(modifiers)) continue;
            if (read != null) throw new NoSuchFieldException("Ambiguous active chunk storage");
            read = MethodHandles.privateLookupIn(owner, storage).unreflectGetter(field);
        }
        if (read == null) throw new NoSuchFieldException("Missing active chunk storage");
        return read;
    }

    @Nullable
    public static RingClientChunkMapAccess get(ClientChunkCache manager) {
        MethodHandle read = getter;
        if (manager == null || read == null) return null;
        try {
            return (RingClientChunkMapAccess) read.invokeExact(manager);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("Cannot read the active client chunk storage", failure);
        }
    }
}
