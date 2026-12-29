package dev.ringworld.client.compat;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

import static org.junit.jupiter.api.Assertions.*;

class RingOptionalRenderMixinsTest {
    @Test void onlyWaitWhenSodiumHasTheTwoPhaseCuller() {
        var node = new ClassNode();
        var field = new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "level",
                "Lnet/minecraft/client/multiplayer/ClientLevel;", null, null);
        node.fields.add(field);
        var prepare = new MethodNode(Opcodes.ACC_PUBLIC, "prepareRenderTrees",
                "(Lnet/caffeinemc/mods/sodium/client/render/viewport/Viewport;"
                + "Lnet/caffeinemc/mods/sodium/client/util/FogParameters;Z)V", null, null);
        node.methods.add(prepare);
        assertFalse(RingOptionalRenderMixins.supportsChartCull(node));
        var consume = new MethodNode(Opcodes.ACC_PRIVATE, "consumeCullTaskResults", "(Z)V", null, null);
        node.methods.add(consume);
        assertTrue(RingOptionalRenderMixins.supportsChartCull(node));
        prepare.desc = "(Lnet/minecraft/client/Camera;" + prepare.desc.substring(1);
        assertTrue(RingOptionalRenderMixins.supportsChartCull(node));
        var overload = new MethodNode(Opcodes.ACC_PUBLIC, "prepareRenderTrees", "()V", null, null);
        node.methods.add(overload);
        assertFalse(RingOptionalRenderMixins.supportsChartCull(node));
        node.methods.remove(overload);
        consume.access |= Opcodes.ACC_STATIC;
        assertFalse(RingOptionalRenderMixins.supportsChartCull(node));
        consume.access = Opcodes.ACC_PRIVATE;
        prepare.desc = "(Z)V";
        assertFalse(RingOptionalRenderMixins.supportsChartCull(node));
    }

    @Test void onlyBindTrackersWithTheCompleteStatusLifecycle() {
        var node = new ClassNode();
        var field = new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "chunkStatus",
                "Lit/unimi/dsi/fastutil/longs/Long2IntOpenHashMap;", null, null);
        node.fields.add(field);
        node.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "onChunkStatusAdded", "(III)V", null, null));
        assertFalse(RingOptionalRenderMixins.supportsChart(node));
        var remove = new MethodNode(Opcodes.ACC_PUBLIC, "onChunkStatusRemoved", "(III)V", null, null);
        node.methods.add(remove);
        assertTrue(RingOptionalRenderMixins.supportsChart(node));
        remove.access |= Opcodes.ACC_STATIC;
        assertFalse(RingOptionalRenderMixins.supportsChart(node));
        remove.access = Opcodes.ACC_PUBLIC;
        remove.desc = "(II)V";
        assertFalse(RingOptionalRenderMixins.supportsChart(node));
        remove.desc = "(III)V";
        field.desc = "Ljava/util/Map;";
        assertFalse(RingOptionalRenderMixins.supportsChart(node));
    }
}
