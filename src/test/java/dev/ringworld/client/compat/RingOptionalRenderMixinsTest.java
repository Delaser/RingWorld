package dev.ringworld.client.compat;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

import static org.junit.jupiter.api.Assertions.*;

class RingOptionalRenderMixinsTest {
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
