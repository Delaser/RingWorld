package dev.ringworld.binding;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import static org.junit.jupiter.api.Assertions.*;

class PassengerSnapshotBindingTest {
    @Test
    void vanillaEitherBroadcastsTheSnapshotOrUsesTheGuardedFilter() throws IOException {
        var server = new ClassNode();
        // The game lives in a separate named module on NeoForge. Class-relative
        // resource lookup there is scoped to the test module, even with a leading slash.
        String resource = "net/minecraft/server/level/ServerEntity.class";
        try (var bytes = PassengerSnapshotBindingTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(bytes, resource);
            new ClassReader(bytes).accept(server, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        var changes = server.methods.stream().filter(m -> m.name.equals("sendChanges")).findFirst().orElseThrow();
        boolean packet = false;
        for (var instruction : changes.instructions) {
            if (!(instruction instanceof MethodInsnNode call)) continue;
            if (call.owner.endsWith("/ClientboundSetPassengersPacket") && call.name.equals("<init>")) {
                packet = true;
            } else if (packet && call.owner.endsWith("/ServerEntity$Synchronizer")) {
                if (call.name.equals("sendToTrackingPlayers")) return;
                assertEquals("sendToTrackingPlayersFiltered", call.name);
                assertTrue(server.methods.stream().anyMatch(m -> (m.name + m.desc).equals(
                        "lambda$sendChanges$0(Ljava/util/List;Lnet/minecraft/server/level/ServerPlayer;)Z")));
                return;
            }
        }
        fail("No tracked passenger snapshot");
    }
}
