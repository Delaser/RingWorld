package dev.ringworld.client.render;

import java.util.HashSet;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class RingPostShaderTest {
    @Test void followsAvailabilityAtEachReloadAndRespectsAnExistingResource() {
        var old = Identifier.parse("minecraft:core/screenquad");
        var replacement = Identifier.parse("minecraft:core/screentriangle");
        var sources = new HashSet<Identifier>();
        assertSame(old, RingPostShader.vertex(old, sources::contains));
        sources.add(Identifier.parse("minecraft:shaders/core/screentriangle.vsh"));
        assertEquals(replacement, RingPostShader.vertex(old, sources::contains));
        sources.add(Identifier.parse("minecraft:shaders/core/screenquad.vsh"));
        assertSame(old, RingPostShader.vertex(old, sources::contains));
    }

    @Test void leavesOtherNamespacesAndUnrelatedVerticesAloneWithoutResourceLookup() {
        for (String id : new String[]{"demo:core/screenquad", "minecraft:core/screentriangle",
                "minecraft:post/rotscale", "minecraft:core/missing"}) {
            var original = Identifier.parse(id);
            assertSame(original, RingPostShader.vertex(original, path -> fail(path.toString())));
        }
    }
}
