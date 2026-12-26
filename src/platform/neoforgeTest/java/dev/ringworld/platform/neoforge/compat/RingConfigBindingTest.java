package dev.ringworld.platform.neoforge.compat;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

final class RingConfigBindingTest {
    private static ClassNode reader() {
        var node = new ClassNode();
        var method = new MethodNode(Opcodes.ACC_STATIC, "initRegisterConfigs",
                "(Lnet/neoforged/fml/event/config/ModConfigEvent;)V", null, null);
        node.methods.add(method);
        for (int i = 0; i < 2; i++) {
            method.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL,
                    "net/neoforged/fml/config/ModConfig", "getFullPath", "()Ljava/nio/file/Path;", false));
            if (i == 0) method.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL,
                    "com/electronwill/nightconfig/toml/TomlParser", "parse",
                    "(Ljava/nio/file/Path;)Lcom/electronwill/nightconfig/core/Config;", false));
        }
        return node;
    }

    @Test void leavesGuardedCallbacksAndLoadSpecificHandlersAlone() {
        var owner = reader();
        assertTrue(RingConfigBinding.unconditionalFileReader(owner));
        owner.methods.getFirst().instructions.insert(new JumpInsnNode(Opcodes.IFNULL, new LabelNode()));
        assertFalse(RingConfigBinding.unconditionalFileReader(owner));
        var loading = reader();
        loading.methods.getFirst().desc = "(Lnet/neoforged/fml/event/config/ModConfigEvent$Loading;)V";
        assertFalse(RingConfigBinding.unconditionalFileReader(loading));
    }

    @Test void skipsAbsentAndDifferentReaders() {
        assertFalse(RingConfigBinding.unconditionalFileReader(new ClassNode()));
        var owner = reader();
        var code = owner.methods.getFirst().instructions;
        code.remove(code.get(1));
        assertFalse(RingConfigBinding.unconditionalFileReader(owner));
        owner = reader();
        owner.methods.getFirst().access = 0;
        assertFalse(RingConfigBinding.unconditionalFileReader(owner));
    }
}
