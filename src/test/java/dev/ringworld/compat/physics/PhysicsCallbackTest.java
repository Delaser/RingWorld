package dev.ringworld.compat.physics;

import static org.junit.jupiter.api.Assertions.*;

import dev.ringworld.compat.physics.mixin.PhysicsSelectorPlugin.Attachment;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.injection.selectors.ElementNode;
import org.spongepowered.asm.mixin.injection.selectors.MatchResult;

final class PhysicsCallbackTest {
    @Test void onlyMatchesTheIntendedMergedHandler() {
        var owner = new ClassNode();
        var method = new MethodNode();
        method.name = "handler$xyz$sable$tick";
        method.desc = "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V";
        var tick = Attachment.parse("tick", null);
        assertEquals(MatchResult.EXACT_MATCH, tick.match(ElementNode.of(owner, method)));
        assertEquals(MatchResult.NONE, Attachment.parse("pre", null).match(ElementNode.of(owner, method)));
        method.name = "handler$xyz$unrelated$tick";
        assertEquals(MatchResult.NONE, tick.match(ElementNode.of(owner, method)));
        method.name = "handler$xyz$sable$tick";
        method.desc = "()V";
        assertEquals(MatchResult.NONE, tick.match(ElementNode.of(owner, method)));
        assertThrows(IllegalArgumentException.class, () -> Attachment.parse("other", null));
    }

    @Test void allFourRuntimeSelectorsArePresentWithoutNativeFields() throws IOException {
        for (String name : List.of("Deck", "Passenger", "Reach")) {
            String resource = "dev/ringworld/compat/physics/mixin/Physics" + name + "Mixin.class";
            var node = new ClassNode();
            try (var bytes = getClass().getClassLoader().getResourceAsStream(resource)) {
                assertNotNull(bytes, resource);
                new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            }
            assertTrue(node.fields.isEmpty(), resource);
            var selectors = new ArrayList<String>();
            for (var method : node.methods) {
                if (method.name.equals("<init>")) continue;
                assertTrue(method.name.startsWith("ringworld$"));
                assertNotNull(method.visibleAnnotations);
                for (var annotation : method.visibleAnnotations) {
                    if (!annotation.desc.startsWith("Lcom/llamalad7/mixinextras/injector/")) continue;
                    var attrs = annotation.values;
                    assertEquals(false, attrs.get(attrs.indexOf("remap") + 1));
                    var targets = (List<?>) attrs.get(attrs.indexOf("method") + 1);
                    assertEquals(1, targets.size());
                    selectors.add((String) targets.getFirst());
                }
            }
            String expected = switch (name) {
                case "Deck" -> "tick";
                case "Passenger" -> "pre";
                default -> "canInteractWithBlock";
            };
            assertEquals(java.util.Collections.nCopies(name.equals("Deck") ? 2 : 1,
                    "@ringworld:attachment(" + expected + ")"), selectors);
        }
    }
}
