package dev.ringworld.compat.create608;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;

/** Require the actual movement layout, independently of any mod version string. */
final class RingCameraBinding {
    private static final String EYE = "com/railwayteam/railways/content/conductor/ConductorEntity";

    private RingCameraBinding() {}

    static boolean supports(String name, boolean client) {
        try (var data = RingCameraBinding.class.getClassLoader().getResourceAsStream(
                name.replace('.', '/') + ".class")) {
            if (data == null) return false;
            var node = new ClassNode();
            new ClassReader(data).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            if (client && name.equals("com.railwayteam.railways.multiloader.PacketSet")) return dispatch(node);
            return accepts(node, client);
        } catch (IOException | IllegalArgumentException unsupported) {
            return false;
        }
    }

    // Forge 1.20.1 decodes on the render thread, then queues the view
    // change behind the chunk packets which follow it on the connection.
    static boolean dispatch(ClassNode node) {
        var methods = node.methods.stream().filter(m -> m.name.equals("handleS2CPacket")).toList();
        if (methods.size() != 1) return false;
        var method = methods.get(0);
        if ((method.access & Opcodes.ACC_STATIC) != 0 || !method.desc.equals(
                "(Lnet/minecraft/client/Minecraft;Lnet/minecraft/network/FriendlyByteBuf;)V")) return false;
        int stage = 0;
        for (var instruction : method.instructions) {
            if (!(instruction instanceof MethodInsnNode call)) continue;
            if (call.owner.equals("java/util/function/Function") && call.name.equals("apply")) {
                if (stage != 0 || !call.desc.equals("(Ljava/lang/Object;)Ljava/lang/Object;")) return false;
                stage = 1;
            } else if (call.owner.equals("net/minecraft/client/Minecraft") && call.name.equals("execute")) {
                if (stage != 1 || !call.desc.equals("(Ljava/lang/Runnable;)V")) return false;
                stage = 2;
            }
        }
        return stage == 2;
    }

    static boolean accepts(ClassNode node, boolean client) {
        for (var method : node.methods) {
            if (!method.name.equals("handle") || (method.access & Opcodes.ACC_STATIC) != 0) continue;
            if (client ? !List.of("(Lnet/minecraft/client/Minecraft;)V", "(Lnet/minecraft/class_310;)V").contains(method.desc)
                    : !List.of("(Lnet/minecraft/server/level/ServerPlayer;)V", "(Lnet/minecraft/class_3222;)V").contains(method.desc))
                continue;
            var operations = new ArrayList<String>();
            for (var instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call) {
                    if (client && call.desc.equals("(D)D") && (call.owner.equals("net/minecraft/class_2828$class_2830")
                            || call.owner.equals("net/minecraft/network/protocol/game/ServerboundMovePlayerPacket$PosRot"))) {
                        if (List.of("getX", "m_134129_", "method_12269").contains(call.name)) operations.add("x");
                        if (List.of("getZ", "m_134146_", "method_12274").contains(call.name)) operations.add("z");
                    } else if (!client && call.owner.equals(node.name) && call.desc.equals("(D)D")
                            && (call.name.equals("clampHorizontal") || call.name.equals("clampVertical"))) {
                        operations.add(call.name);
                    }
                } else if (!client && instruction instanceof FieldInsnNode field
                        && field.getOpcode() == Opcodes.GETFIELD && field.owner.equals(EYE)
                        && field.desc.equals("D") && (field.name.startsWith("firstGood")
                        || field.name.startsWith("lastGood"))) {
                    operations.add(field.name);
                }
            }
            return client ? operations.equals(List.of("x", "z"))
                    : operations.equals(List.of("clampHorizontal", "clampVertical", "clampHorizontal",
                            "firstGoodX", "firstGoodY", "firstGoodZ", "lastGoodX", "lastGoodY", "lastGoodZ"));
        }
        return false;
    }
}
