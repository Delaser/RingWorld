package dev.ringworld.platform.neoforge.compat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Require the actual movement layout, independently of any mod version string. */
public final class RingCameraBinding implements IMixinConfigPlugin {
    private static final String EYE = "com/railwayteam/railways/content/conductor/ConductorEntity";

    private static final String POS = "net/minecraft/network/protocol/game/ServerboundMovePlayerPacket$PosRot";

    @Override public void onLoad(String name) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String target, String mixin) {
        if (mixin.endsWith(".RailCameraMoveMixin")) return supports(target, false);
        if (mixin.endsWith(".RailCameraCorrectionMixin")) return supports(target, true);
        return true;
    }
    @Override public void acceptTargets(Set<String> own, Set<String> other) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}

    static boolean supports(String name, boolean client) {
        try (var data = RingCameraBinding.class.getClassLoader().getResourceAsStream(
                name.replace('.', '/') + ".class")) {
            if (data == null) return false;
            var node = new ClassNode();
            new ClassReader(data).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return accepts(node, client);
        } catch (IOException | IllegalArgumentException unsupported) {
            return false;
        }
    }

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
