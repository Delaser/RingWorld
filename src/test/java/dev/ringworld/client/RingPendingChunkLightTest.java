package dev.ringworld.client;

import dev.ringworld.client.chunk.RingPendingChunkLight;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RingPendingChunkLightTest {
    @Test void firstEditAppliesOnlyItsOwnColumnInPacketOrder() {
        var index = new RingPendingChunkLight();
        var output = new StringBuilder();
        var unrelated = index.schedule(0, () -> output.append("other "));
        var full = index.schedule(-1, () -> output.append("full "));
        var change = index.schedule(-1, () -> output.append("delta "));
        index.beforeEdit(-1);
        output.append("edit ");
        index.beforeEdit(-1);
        assertEquals("full delta edit ", output.toString());
        unrelated.run();
        full.run();
        change.run();
        assertEquals("full delta edit other ", output.toString());
    }

    @Test void lateCallbacksCannotConsumeReloadedColumnOrAnotherLevel() {
        var first = new RingPendingChunkLight();
        var second = new RingPendingChunkLight();
        var output = new StringBuilder();
        var old = first.schedule(1, () -> output.append('a'));
        var forget = first.schedule(1, () -> output.append('b'));
        var replacement = first.schedule(1, () -> output.append('c'));
        var nether = second.schedule(1, () -> output.append('d'));
        old.run();
        first.beforeEdit(1);
        var later = first.schedule(1, () -> output.append('e'));
        forget.run();
        replacement.run();
        assertEquals("abc", output.toString());
        nether.run();
        later.run();
        first.beforeEdit(1);
        assertEquals("abcde", output.toString());
    }
}
