package dev.ringworld.world;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;

class RingTemplateCacheTest {
    @Test void nestedTemplateUpgradeCanLoadAnotherIdInTheSameBin() {
        var cache = new ConcurrentHashMap<String, String>();
        assertEquals("Aa".hashCode(), "BB".hashCode());
        assertThrows(IllegalStateException.class, () -> cache.computeIfAbsent("Aa", a ->
                cache.computeIfAbsent("BB", b -> "inner")));
        assertEquals("outer", RingTemplateCache.get(cache, "Aa", a -> {
            assertEquals("inner", RingTemplateCache.get(cache, "BB", b -> "inner"));
            return "outer";
        }));
        assertEquals("inner", cache.get("BB"));
        assertEquals(2, cache.size());
    }

    @Test void aWinnerPublishedWhileDecodingIsReturnedAndKept() {
        var cache = new ConcurrentHashMap<String, Object>();
        var winner = new Object();
        assertSame(winner, RingTemplateCache.get(cache, "template", id -> {
            cache.put(id, winner);
            return new Object();
        }));
        assertSame(winner, RingTemplateCache.get(cache, "template", id -> fail("cache hit")));
    }

    @Test void preserveNegativeLookupsAndRetryAfterFailure() {
        var cache = new ConcurrentHashMap<String, Optional<String>>();
        assertThrows(IllegalArgumentException.class, () -> RingTemplateCache.get(cache, "id",
                id -> { throw new IllegalArgumentException("bad data"); }));
        assertTrue(cache.isEmpty());
        assertEquals(Optional.empty(), RingTemplateCache.get(cache, "id", k -> Optional.empty()));
        assertEquals(Optional.empty(), RingTemplateCache.get(cache, "id", k -> fail("cached absence")));
    }
}
