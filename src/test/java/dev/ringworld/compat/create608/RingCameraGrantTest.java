package dev.ringworld.compat.create608;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import static org.junit.jupiter.api.Assertions.*;

class RingCameraGrantTest {
    @Test void requireOneDecodeFollowedByOneMinecraftDispatch() {
        var node = new ClassNode();
        var method = new MethodNode(0, "handleS2CPacket",
                "(Lnet/minecraft/client/Minecraft;Lnet/minecraft/network/FriendlyByteBuf;)V", null, null);
        node.methods.add(method);
        var apply = new MethodInsnNode(Opcodes.INVOKEINTERFACE, "java/util/function/Function", "apply",
                "(Ljava/lang/Object;)Ljava/lang/Object;", true);
        var execute = new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "net/minecraft/client/Minecraft", "execute",
                "(Ljava/lang/Runnable;)V", false);
        method.instructions.add(execute);
        assertFalse(RingCameraBinding.dispatch(node));
        method.instructions.add(apply);
        assertFalse(RingCameraBinding.dispatch(node));
        method.instructions.remove(execute);
        method.instructions.add(execute);
        assertTrue(RingCameraBinding.dispatch(node));
        method.instructions.add(execute.clone(null));
        assertFalse(RingCameraBinding.dispatch(node));
    }
}
