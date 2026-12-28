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

    @Test void selectionMustNotLinkMinecraftWhileMixinTransformsIt() throws IOException {
        var node = new ClassNode();
        try (var bytes = Attachment.class.getResourceAsStream("PhysicsSelectorPlugin$Attachment.class")) {
            assertNotNull(bytes);
            new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        for (var m : node.methods) {
            for (var i : m.instructions) {
                if (i instanceof org.objectweb.asm.tree.LdcInsnNode ldc
                        && ldc.cst instanceof org.objectweb.asm.Type type) {
                    assertFalse(type.getDescriptor().contains("net/minecraft/"), m.name);
                }
            }
        }
        var owner = new ClassNode();
        var method = new MethodNode();
        method.name = "redirect$abc$sable$fixRidingBoundingBox";
        String box = "Lnet/minecraft/class_238;";
        method.desc = "(" + box + box + ")" + box;
        var seat = Attachment.parse("fixRidingBoundingBox", null);
        assertEquals(MatchResult.EXACT_MATCH, seat.match(ElementNode.of(owner, method)));
        method.desc = "(" + box + box + ")Lnet/minecraft/world/phys/AABB;";
        assertEquals(MatchResult.NONE, seat.match(ElementNode.of(owner, method)));
        method.name = "handler$xyz$sable$canInteractWithBlock";
        for (String pos : List.of("Lnet/minecraft/core/BlockPos;", "Lnet/minecraft/class_2338;")) {
            method.desc = "(" + pos + "DLorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V";
            assertEquals(MatchResult.EXACT_MATCH, Attachment.parse("canInteractWithBlock", null)
                    .match(ElementNode.of(owner, method)));
        }
    }

    @Test void physicalSeatOnlyMatchesTheTwoBoxRedirect() {
        var owner = new ClassNode();
        var method = new MethodNode();
        var selector = Attachment.parse("fixRidingBoundingBox", null);
        method.name = "redirect$abc123$sable$fixRidingBoundingBox";
        String box = org.objectweb.asm.Type.getDescriptor(net.minecraft.world.phys.AABB.class);
        method.desc = "(" + box + box + ")" + box;
        assertEquals(MatchResult.EXACT_MATCH, selector.match(ElementNode.of(owner, method)));
        method.name = "handler$abc123$sable$fixRidingBoundingBox";
        assertEquals(MatchResult.NONE, selector.match(ElementNode.of(owner, method)));
        method.name = "redirect$abc123$sable$fixRidingBoundingBox";
        method.desc = "(" + box + ")" + box;
        assertEquals(MatchResult.NONE, selector.match(ElementNode.of(owner, method)));
    }

    @Test void runtimeSelectorsArePresentWithoutNativeFields() throws IOException {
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
            if (name.equals("Reach")) {
                assertEquals(List.of("@ringworld:attachment(canInteractWithBlock)",
                        "@ringworld:attachment(fixRidingBoundingBox)"), selectors.stream().sorted().toList());
                continue;
            }
            String expected = switch (name) {
                case "Deck" -> "tick";
                case "Passenger" -> "pre";
                default -> throw new AssertionError(name);
            };
            assertEquals(java.util.Collections.nCopies(name.equals("Deck") ? 2 : 1,
                    "@ringworld:attachment(" + expected + ")"), selectors);
        }
    }
}
