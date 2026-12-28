package dev.ringworld.server;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

class RingRailCapabilityTest {
    private static ClassNode node() {
        var type = new ClassNode();
        type.name = "example/TrackNodeLocation";
        type.superName = "net/minecraft/core/Vec3i";
        String key = "Lnet/minecraft/resources/ResourceKey;";
        type.fields.add(new FieldNode(Opcodes.ACC_PUBLIC, "dimension", key, null, null));
        type.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "in", "(" + key + ")L" + type.name + ";", null, null));
        type.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "getLocation", "()Lnet/minecraft/world/phys/Vec3;", null, null));
        return type;
    }

    @Test void structuralCapabilityDoesNotRequireAVersion() {
        assertTrue(RingOptionalChunkMixins.supportsNode(node()));
        assertFalse(new RingOptionalChunkMixins().shouldApplyMixin(
                "example.UnknownRail", "dev.ringworld.mixin.rail.RailNodeMixin"));
    }

    @Test void missingOrChangedContractIsOptional() {
        var type = node();
        type.fields.clear();
        assertFalse(RingOptionalChunkMixins.supportsNode(type));
        type = node();
        type.fields.getFirst().access |= Opcodes.ACC_STATIC;
        assertFalse(RingOptionalChunkMixins.supportsNode(type));
        type = node();
        type.superName = "java/lang/Object";
        assertFalse(RingOptionalChunkMixins.supportsNode(type));
        type = node();
        type.methods.getFirst().desc = "(Ljava/lang/String;)V";
        assertFalse(RingOptionalChunkMixins.supportsNode(type));
        type = node();
        type.methods.removeLast();
        assertFalse(RingOptionalChunkMixins.supportsNode(type));
    }

    @Test void onlyBindMatchingVehicleShadows() {
        var type = new ClassNode();
        var get = new MethodNode(Opcodes.ACC_PUBLIC, "getDimension", "()Lnet/minecraft/resources/ResourceKey;", null, null);
        var field = new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "entities", "Ljava/util/Map;", null, null);
        assertFalse(RingOptionalChunkMixins.supportsBogey(type));
        assertFalse(RingOptionalChunkMixins.supportsCarriage(type));
        type.methods.add(get);
        type.fields.add(field);
        assertTrue(RingOptionalChunkMixins.supportsBogey(type));
        assertTrue(RingOptionalChunkMixins.supportsCarriage(type));
        field.access |= Opcodes.ACC_STATIC;
        get.access |= Opcodes.ACC_STATIC;
        assertFalse(RingOptionalChunkMixins.supportsBogey(type));
        assertFalse(RingOptionalChunkMixins.supportsCarriage(type));
    }

    @Test void collisionNeedsTwoContactsAndTheExactTrainSignature() {
        for (String root : new String[]{"com/simibubi/create/", "com/zurrtum/create/"}) {
            var type = new ClassNode();
            type.name = root + "content/trains/entity/Train";
            String pair = root.contains("zurrtum") ? "com/zurrtum/create/" : "net/createmod/";
            var method = new MethodNode(Opcodes.ACC_PUBLIC, "findCollidingTrain",
                    "(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/phys/Vec3;"
                            + "Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/resources/ResourceKey;)L"
                            + pair + "catnip/data/Pair;", null, null);
            type.methods.add(method);
            for (int count = 1; count <= 3; count++) {
                method.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL,
                        root + "content/trains/entity/TravellingPoint", "getPosition",
                        "(L" + root + "content/trains/graph/TrackGraph;)Lnet/minecraft/world/phys/Vec3;", false));
                assertEquals(count == 2, RingOptionalChunkMixins.supportsCollision(type));
            }
            method.instructions.remove(method.instructions.getLast());
            method.access |= Opcodes.ACC_STATIC;
            assertFalse(RingOptionalChunkMixins.supportsCollision(type));
            method.access = Opcodes.ACC_PUBLIC;
            method.desc = method.desc.replace("ResourceKey", "Holder");
            assertFalse(RingOptionalChunkMixins.supportsCollision(type));
        }
    }
}
