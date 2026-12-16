package dev.ringworld.world;

import java.util.concurrent.ConcurrentMap;
import java.util.function.Function;

/** Upgrading an old structure through DataFixerUpper can yield to another
 * structure start on this worker. Never hold a map reservation across that
 * load, even distinct template identifiers can share a hash bin. */
public final class RingTemplateCache {
    private RingTemplateCache() {}

    public static <K, V> V get(ConcurrentMap<K, V> cache, K key, Function<K, V> load) {
        V cached = cache.get(key);
        if (cached != null) return cached;
        V value = load.apply(key);
        if (value == null) return null;
        // A concurrent miss may duplicate decoding. All callers use the
        // published winner, including when that winner is Optional.empty().
        V winner = cache.putIfAbsent(key, value);
        return winner == null ? value : winner;
    }
}
