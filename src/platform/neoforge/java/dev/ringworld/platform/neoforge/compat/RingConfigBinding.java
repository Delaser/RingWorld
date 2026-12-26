package dev.ringworld.platform.neoforge.compat;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;

/** Leave conditional readers and callbacks with a separate unload path alone. */
final class RingConfigBinding {
    private RingConfigBinding() {}

    static boolean unconditionalFileReader(ClassNode owner) {
        for (var method : owner.methods) {
            if (!method.name.equals("initRegisterConfigs")
                    || !method.desc.equals("(Lnet/neoforged/fml/event/config/ModConfigEvent;)V")
                    || (method.access & Opcodes.ACC_STATIC) == 0) continue;
            if (!method.tryCatchBlocks.isEmpty()) return false;
            int paths = 0;
            boolean parsed = false;
            for (var instruction : method.instructions) {
                if (instruction instanceof JumpInsnNode || instruction instanceof LookupSwitchInsnNode
                        || instruction instanceof TableSwitchInsnNode) return false;
                if (!(instruction instanceof MethodInsnNode call)) continue;
                if (call.owner.equals("net/neoforged/fml/config/ModConfig")
                        && call.name.equals("getFullPath") && call.desc.equals("()Ljava/nio/file/Path;")) paths++;
                if (paths == 1 && call.owner.equals("com/electronwill/nightconfig/toml/TomlParser")
                        && call.name.equals("parse") && call.desc.startsWith("(Ljava/nio/file/Path;")) parsed = true;
            }
            return parsed && paths == 2;
        }
        return false;
    }
}
