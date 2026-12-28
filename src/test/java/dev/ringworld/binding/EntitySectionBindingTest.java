package dev.ringworld.binding;

import java.io.IOException;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import static org.junit.jupiter.api.Assertions.*;

final class EntitySectionBindingTest {
    @Test
    void bothFilteredAndUnfilteredLookupsProjectExactlyOneBox() throws IOException {
        var handler = read("dev/ringworld/mixin/EntityTrackingSectionMixin").methods.stream()
                .filter(m -> m.name.equals("ringworld$storedBounds")).findFirst().orElseThrow();
        var wrap = Stream.of(handler.visibleAnnotations, handler.invisibleAnnotations)
                .filter(java.util.Objects::nonNull).flatMap(List::stream)
                .filter(a -> a.desc.endsWith("/WrapOperation;")).findFirst().orElseThrow();
        var selectors = (List<?>) value(wrap, "method");
        assertEquals(2, value(wrap, "require"));
        assertEquals(2, value(wrap, "allow"));
        var at = (AnnotationNode) ((List<?>) value(wrap, "at")).getFirst();
        var target = value(at, "target");
        var selected = read("net/minecraft/world/level/entity/EntitySection").methods.stream()
                .filter(m -> selectors.contains(m.name + m.desc)).toList();
        assertEquals(2, selected.size());
        for (var m : selected) {
            assertEquals("getEntities", m.name);
            int matches = 0;
            for (var insn : m.instructions) {
                if (insn instanceof MethodInsnNode call &&
                        target.equals("L" + call.owner + ";" + call.name + call.desc)) matches++;
            }
            assertEquals(1, matches, m.desc);
        }
    }

    private static Object value(AnnotationNode node, String key) {
        for (int i = 0; i < node.values.size(); i += 2)
            if (node.values.get(i).equals(key)) return node.values.get(i + 1);
        throw new AssertionError("Missing " + key + " on " + node.desc);
    }

    private static ClassNode read(String owner) throws IOException {
        try (var bytes = EntitySectionBindingTest.class.getClassLoader().getResourceAsStream(owner + ".class")) {
            assertNotNull(bytes, owner);
            var node = new ClassNode(Opcodes.ASM9);
            new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }
}
