package dev.ringworld.client.compat;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import static org.junit.jupiter.api.Assertions.*;

final class RingStoredPositionBindingTest {
    @Test
    void boardingChecksTheResolvedPairBeforeProjectionOrCacheMovement() throws IOException {
        var teleport = read("mixin/ClientPlayNetworkHandlerMixin", "ringworld$logicalTeleport");
        int owned = call(teleport, "ownsPosition");
        assertTrue(call(teleport, "getRelativeArguments") < owned);
        assertTrue(call(teleport, "getX") < owned && call(teleport, "getZ") < owned);
        assertTrue(owned < call(teleport, "nearestImageX"));
        assertTrue(owned < call(teleport, "nearestImageZ"));
        assertTrue(owned < call(teleport, "rekeyClientChart"));
        int relativeAxes = 0;
        for (int i = 0; i < owned; i++) {
            if (teleport.instructions.get(i) instanceof FieldInsnNode field
                    && field.owner.endsWith("/RelativeMovement")
                    && (field.name.equals("X") || field.name.equals("Z"))) relativeAxes++;
        }
        assertEquals(2, relativeAxes);
        // Return the unchanged packet when a provider owns the resolved pair.
        var branch = next(teleport.instructions.get(owned));
        assertEquals(Opcodes.IFEQ, branch.getOpcode());
        assertEquals(Opcodes.ALOAD, next(branch).getOpcode());
        assertEquals(Opcodes.ARETURN, next(next(branch)).getOpcode());
    }

    @Test
    void privateCoordinatesCannotTriggerAChartShift() throws IOException {
        var tick = read("chart/ClientChartRebase", "tick");
        int owned = call(tick, "ownsPosition");
        assertTrue(owned < call(tick, "plan"));
        assertEquals(Opcodes.RETURN, next(next(tick.instructions.get(owned))).getOpcode());
    }

    private static AbstractInsnNode next(AbstractInsnNode node) {
        do node = node.getNext(); while (node.getOpcode() < 0);
        return node;
    }

    private static int call(MethodNode method, String name) {
        for (var instruction : method.instructions) {
            if (instruction instanceof MethodInsnNode call && call.name.equals(name))
                return method.instructions.indexOf(call);
        }
        throw new AssertionError(method.name + " missing " + name);
    }

    private static MethodNode read(String owner, String name) throws IOException {
        String resource = "dev/ringworld/client/" + owner + ".class";
        try (var bytes = RingStoredPositionBindingTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(bytes, resource);
            var node = new ClassNode();
            new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node.methods.stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow();
        }
    }
}
