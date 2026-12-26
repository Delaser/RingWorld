package dev.ringworld.client.compat;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;

import static org.junit.jupiter.api.Assertions.*;

class RingRendererMixinPluginTest {
    @Test
    void aChangedOrAbsentInterpolationLayoutDoesNotEnableTheAdapter() {
        assertFalse(RingRendererMixinPlugin.hasFlightHistory(null));
        ClassNode owner = new ClassNode();
        for (String name : new String[]{"x", "z", "lastX", "lastY", "lastZ", "secondLastX", "secondLastY", "secondLastZ"})
            owner.fields.add(new FieldNode(0, name, "D", null, null));
        assertFalse(RingRendererMixinPlugin.hasFlightHistory(owner));
        owner.fields.add(new FieldNode(0, "interpolationSteps", "I", null, null));
        assertTrue(RingRendererMixinPlugin.hasFlightHistory(owner));
        FieldNode target = owner.fields.getFirst();
        target.access = Opcodes.ACC_FINAL;
        assertFalse(RingRendererMixinPlugin.hasFlightHistory(owner));
        target.access = Opcodes.ACC_STATIC;
        assertFalse(RingRendererMixinPlugin.hasFlightHistory(owner));
        target.access = 0;
        target.desc = "F";
        assertFalse(RingRendererMixinPlugin.hasFlightHistory(owner));
    }
}
