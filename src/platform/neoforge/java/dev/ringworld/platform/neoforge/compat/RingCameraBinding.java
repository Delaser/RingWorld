package dev.ringworld.platform.neoforge.compat;

import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;

/** Require the actual movement layout, independently of any mod version string. */
public final class RingCameraBinding {
    private static final String EYE = "com/railwayteam/railways/content/conductor/ConductorEntity";

    private static final String POS = "net/minecraft/network/protocol/game/ServerboundMovePlayerPacket$PosRot";

    private RingCameraBinding() {}

    static boolean accepts(ClassNode node, boolean client) {
        for (var method : node.methods) {
            String descriptor = client ? "(Lnet/minecraft/client/player/LocalPlayer;)V"
                    : "(Lnet/minecraft/server/level/ServerPlayer;)V";
            if (!method.name.equals("handle") || !method.desc.equals(descriptor)
                    || (method.access & Opcodes.ACC_STATIC) != 0) continue;

            var operations = new ArrayList<String>();
            for (var instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call) {
                    if (client && call.owner.equals(POS) && call.desc.equals("(D)D")
                            && (call.name.equals("getX") || call.name.equals("getZ"))) {
                        operations.add(call.name);
                    } else if (client && call.owner.equals(EYE) && call.desc.equals("(DDD)V")
                            && (call.name.equals("syncPacketPositionCodec") || call.name.equals("setPos"))) {
                        operations.add(call.name);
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
            return client ? operations.equals(List.of("getX", "getZ", "syncPacketPositionCodec", "setPos"))
                    : operations.equals(List.of("clampHorizontal", "clampVertical", "clampHorizontal",
                            "firstGoodX", "firstGoodY", "firstGoodZ", "lastGoodX", "lastGoodY", "lastGoodZ"));
        }
        return false;
    }
}
