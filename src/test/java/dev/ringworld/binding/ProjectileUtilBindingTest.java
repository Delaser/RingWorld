package dev.ringworld.binding;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import static org.junit.jupiter.api.Assertions.*;

/** Read compiled selectors against the actual game on each loader without initializing the game. */
final class ProjectileUtilBindingTest {
    private static final String UTIL = "net/minecraft/world/entity/projectile/ProjectileUtil";
    private static final String MIXIN = "dev/ringworld/mixin/ProjectileUtilMixin";
    private static final String INJECTION =
            "Lcom/llamalad7/mixinextras/injector/ModifyExpressionValue;";

    @Test
    void clipsTheCandidateBeforeBothPiercingPasses() throws IOException {
        verify("ringworld$piercingBox", 2);
    }

    @Test
    void selectionAndImpactEachClipOnce() throws IOException {
        verify("ringworld$selectionBox", 1);
        verify("ringworld$projectileBox", 1);
    }

    private static void verify(String name, int count) throws IOException {
        MethodNode handler = read(MIXIN).methods.stream().filter(m -> m.name.equals(name))
                .findFirst().orElseThrow();
        AnnotationNode injector = Stream.concat(annotations(handler.visibleAnnotations),
                annotations(handler.invisibleAnnotations)).filter(a -> a.desc.equals(INJECTION))
                .findFirst().orElseThrow();
        var selectors = (List<?>) value(injector, "method");
        var points = (List<?>) value(injector, "at");
        assertEquals(1, points.size());
        var at = (AnnotationNode) points.getFirst();
        assertEquals("INVOKE", value(at, "value"));
        String target = (String) value(at, "target");
        assertEquals("Lnet/minecraft/world/entity/Entity;getBoundingBox()Lnet/minecraft/world/phys/AABB;", target);
        var matches = read(UTIL).methods.stream().filter(m -> selectors.contains(m.name + m.desc)).toList();
        assertEquals(1, matches.size(), name + " must select exactly one complete descriptor on this game");
        var calls = new ArrayList<String>();
        for (var instruction : matches.getFirst().instructions) {
            if (instruction instanceof MethodInsnNode call) {
                String descriptor = "L" + call.owner + ";" + call.name + call.desc;
                if (descriptor.equals(target)) calls.add(descriptor);
            }
        }
        assertEquals(count, calls.size(), matches.getFirst().desc);
        if (count > 1) assertEquals(count, value(injector, "require"));
    }

    private static Stream<AnnotationNode> annotations(List<AnnotationNode> list) {
        return list == null ? Stream.empty() : list.stream();
    }

    private static Object value(AnnotationNode node, String name) {
        for (int i = 0; i < node.values.size(); i += 2)
            if (node.values.get(i).equals(name)) return node.values.get(i + 1);
        throw new AssertionError("Missing " + name + " in " + node.desc);
    }

    private static ClassNode read(String owner) throws IOException {
        try (var bytes = ProjectileUtilBindingTest.class.getClassLoader().getResourceAsStream(owner + ".class")) {
            assertNotNull(bytes, owner);
            var node = new ClassNode(Opcodes.ASM9);
            new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }
}
