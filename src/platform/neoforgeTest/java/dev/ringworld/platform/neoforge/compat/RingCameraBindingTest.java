package dev.ringworld.platform.neoforge.compat;

import static org.junit.jupiter.api.Assertions.*;

import dev.ringworld.world.RingCameraSpace;
import dev.ringworld.world.RingChunkFilter;
import dev.ringworld.world.RingGeometry;
import java.util.List;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

final class RingCameraBindingTest {
    private static final String EYE = "com/railwayteam/railways/content/conductor/ConductorEntity";

    @Test void nearAndFarClientsReportTheSameStepAndKeepRealCorrections() {
        var world = new RingGeometry(128, 2048);
        for (int lap : new int[]{-52, -1, 0, 1, 52}) {
            double eye = -9.5 + 2048 * lap;
            assertEquals(2038.5, RingCameraSpace.x(world, eye, 2038.5));
            assertEquals(eye + .125, RingCameraSpace.x(world, 2038.625, eye));
            assertEquals(eye - 175, RingCameraSpace.x(world, 1863.5, eye));
            assertEquals(eye, RingCameraSpace.z(world, eye, 2038.5));
        }
        assertEquals(-9.5, RingCameraSpace.x(null, -9.5, 2038.5));
        assertEquals(Double.POSITIVE_INFINITY, RingCameraSpace.x(world, Double.POSITIVE_INFINITY, 0));
        assertTrue(Double.isNaN(RingCameraSpace.z(world.netherTorus(), Double.NaN, 0)));
    }

    @Test void bothGoodSamplesStayBesideTheCameraAcrossEitherBoundary() {
        var torus = new RingGeometry(128, 2048).netherTorus();
        assertEquals(-.25, RingCameraSpace.x(torus, 2047.75, .125));
        assertEquals(2048.125, RingCameraSpace.x(torus, .125, 2047.75));
        assertEquals(-.25, RingCameraSpace.z(torus, 1023.75, .125));
        assertEquals(1024.125, RingCameraSpace.z(torus, .125, 1023.75));
    }

    @Test void requiresBothAxesAndBothMovementHistories() {
        var packet = new ClassNode();
        packet.name = "example/Packet";
        var method = new MethodNode(0, "handle", "(Lnet/minecraft/server/level/ServerPlayer;)V", null, null);
        packet.methods.add(method);
        for (String name : List.of("clampHorizontal", "clampVertical", "clampHorizontal"))
            method.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, packet.name, name, "(D)D"));
        for (String prefix : List.of("firstGood", "lastGood")) {
            for (String axis : List.of("X", "Y", "Z"))
                method.instructions.add(new FieldInsnNode(Opcodes.GETFIELD, EYE, prefix + axis, "D"));
        }
        assertTrue(RingCameraBinding.accepts(packet, false));
        method.instructions.remove(method.instructions.getLast());
        assertFalse(RingCameraBinding.accepts(packet, false));
    }

    @Test void requiresBothPositionAndCodecInTheClientHandler() {
        var client = new ClassNode();
        var method = new MethodNode(0, "handle", "(Lnet/minecraft/client/player/LocalPlayer;)V", null, null);
        client.methods.add(method);
        String pos = "net/minecraft/network/protocol/game/ServerboundMovePlayerPacket$PosRot";
        for (String name : List.of("getX", "getZ"))
            method.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, pos, name, "(D)D"));
        method.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, EYE, "syncPacketPositionCodec", "(DDD)V"));
        assertFalse(RingCameraBinding.accepts(client, true));
        method.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, EYE, "setPos", "(DDD)V"));
        assertTrue(RingCameraBinding.accepts(client, true));
        method.instructions.remove(method.instructions.getFirst());
        assertFalse(RingCameraBinding.accepts(client, true));
        method.instructions.insert(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, pos, "getX", "(D)D"));
        method.access = Opcodes.ACC_STATIC;
        assertFalse(RingCameraBinding.accepts(client, true));
    }

    @Test void currentAndPriorWindowsIncludeSeamNeighboursButNotRemoteCells() {
        var world = new RingGeometry(128, 2048);
        var center = new ChunkPos(127, 2);
        assertFalse(ChunkTrackingView.of(center, 6).contains(0, 2));
        var old = new RingChunkFilter(center, 6, world);
        assertTrue(old.contains(0, 2));
        assertFalse(old.contains(64, 2));
        var next = new RingChunkFilter(new ChunkPos(0, 2), 6, world);
        assertTrue(next.contains(127, 2));
        assertFalse(next.contains(0, 63));
        var corner = new RingChunkFilter(new ChunkPos(0, 0), 6, world.netherTorus());
        assertTrue(corner.contains(127, 63));
        assertFalse(corner.contains(127, 32));
    }
}
