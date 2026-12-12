package dev.ringworld.client.compat;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import java.util.ArrayList;
import java.util.List;

import static org.objectweb.asm.Opcodes.*;

/**
 * Create 6.0.8 has two runtime namespaces, and the carriage locals have an
 * optional concrete type. Bind the paired values at their producers, verifying
 * the layout before touching either method. No Create classes in the mod ABI.
 */
final class TrainRenderBindings {
    private static final String HELPER = "dev/ringworld/client/compat/TrainRenderCoordinates";
    private static final String OBJECT = "Ljava/lang/Object;";

    private TrainRenderBindings() { }

    static void apply(ClassNode target) {
        boolean wheel = target.name.endsWith("/CarriageBogey");
        String method = wheel ? "updateAngles" : "renderAll";
        var matches = target.methods.stream().filter(m -> m.name.equals(method)).toList();
        check(matches.size() == 1);
        MethodNode body = matches.get(0);
        if (wheel) {
            var points = calls(body, "/TravellingPoint", "getPosition");
            check(points.size() == 2 && points.get(0).desc.equals(points.get(1).desc));
            local(points.get(0).getNext(), ASTORE, 8);
            local(points.get(1).getNext(), ASTORE, 9);
            String vec = Type.getReturnType(points.get(1).desc).getInternalName();
            // The trailing point is on the stack. Match it to the leading
            // contact for the subtraction, leaving signed wheel travel intact.
            body.instructions.insert(points.get(1), transform("contact", vec, 8, 1));
        } else {
            var first = calls(body, "/Couple", "getSecond");
            var second = calls(body, "/Couple", "getFirst");
            var light = calls(body, "/CarriageCouplingRenderer", "getPackedLightCoords");
            check(first.size() == 1 && second.size() == 1 && light.size() == 2);
            String vec = Type.getArgumentTypes(body.desc)[2].getInternalName();
            var start = anchor(first.get(0), vec, 18);
            var end = anchor(second.get(0), vec, 19);
            local(light.get(0).getPrevious(), FLOAD, 6);
            local(light.get(1).getPrevious(), FLOAD, 6);
            var owner = light.get(0).getPrevious().getPrevious();
            local(owner, ALOAD, 13);
            local(light.get(1).getPrevious().getPrevious(), ALOAD, 15);
            // Match (entity2 - entity1).add(anchor2).subtract(camera).
            var adds = calls(body, vec, null).stream().filter(m ->
                    m.desc.equals("(L" + vec + ";)L" + vec + ";")
                    && isLocal(previous(m), ALOAD, 19)
                    && isLocal(m.getNext(), ALOAD, 2)).toList();
            check(adds.size() == 1);
            // Intrinsic 64-block culling precedes the two rigid transforms.
            body.instructions.insert(start, transform("near", vec, 2));
            body.instructions.insert(end, transform("near", vec, 2));
            InsnList endpoints = new InsnList();
            for (int i = 0; i < 2; i++) {
                endpoints.add(new VarInsnNode(ALOAD, 18 + i));
                endpoints.add(transform("endpoint", vec, 2, 13 + 2 * i));
                endpoints.add(new VarInsnNode(ASTORE, 18 + i));
            }
            body.instructions.insertBefore(owner, endpoints);
            body.instructions.insert(adds.get(0), transform("secondHead", vec, 19));
        }
        body.maxStack = Math.max(body.maxStack, 4);
    }

    private static AbstractInsnNode anchor(MethodInsnNode getter, String vec, int slot) {
        var cast = getter.getNext();
        check(cast instanceof TypeInsnNode type && type.getOpcode() == CHECKCAST && vec.equals(type.desc));
        local(cast.getNext(), ASTORE, slot);
        return cast;
    }

    private static InsnList transform(String name, String vec, int... slots) {
        InsnList code = new InsnList();
        for (int slot : slots) code.add(new VarInsnNode(ALOAD, slot));
        boolean endpoint = name.equals("endpoint");
        if (endpoint) code.add(new VarInsnNode(FLOAD, 6));
        String descriptor = "(" + OBJECT.repeat(1 + slots.length) + (endpoint ? "F" : "") + ")" + OBJECT;
        code.add(new MethodInsnNode(INVOKESTATIC, HELPER, name, descriptor, false));
        code.add(new TypeInsnNode(CHECKCAST, vec));
        return code;
    }

    private static List<MethodInsnNode> calls(MethodNode body, String owner, String name) {
        List<MethodInsnNode> result = new ArrayList<>();
        for (var node : body.instructions) {
            if (node instanceof MethodInsnNode call && call.owner.endsWith(owner)
                    && (name == null || call.name.equals(name))) result.add(call);
        }
        return result;
    }

    private static AbstractInsnNode previous(AbstractInsnNode node) {
        do { node = node.getPrevious(); } while (node != null && node.getOpcode() < 0);
        return node;
    }

    private static boolean isLocal(AbstractInsnNode node, int opcode, int slot) {
        return node instanceof VarInsnNode var && var.getOpcode() == opcode && var.var == slot;
    }

    private static void local(AbstractInsnNode node, int opcode, int slot) {
        check(isLocal(node, opcode, slot));
    }

    private static void check(boolean valid) {
        if (!valid) throw new IllegalStateException("Unexpected Create 6.0.8 train render layout");
    }
}
