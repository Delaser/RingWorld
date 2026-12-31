package dev.ringworld.net;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RingProtocolTransportSurfaceTest {
    private static final String SETTINGS = "dev/ringworld/net/RingSettingsPayload";
    private static final String SKY = "dev/ringworld/net/RingSkyProfilePayload";
    private static final String PREVIEW = "dev/ringworld/net/RingTerrainPreviewPayload";
    private static final String BUILDING = "dev/ringworld/net/RingBuildingSettingsPayload";
    private static final Set<String> REQUIRED = Set.of(SETTINGS, SKY, BUILDING, PREVIEW);

    @Test
    void activeLoaderRegistersRequiresAndRoutesAllReviewedChannels() throws Exception {
        String sharedClient = "dev/ringworld/client/RingClientPlay";
        String sharedServer = "dev/ringworld/net/RingServerPlay";
        String fabricServer = "dev/ringworld/net/RingWorldNetworking";
        String forgeServer = "dev/ringworld/platform/forge/ForgePlayChannels";
        boolean fabric = isPresent(fabricServer);
        assertTrue(fabric != isPresent(forgeServer), "one active loader transport per test graph");

        ClassSignals client = read(sharedClient);
        assertTrue(client.method("register").idOwners.containsAll(REQUIRED));
        for (String action : List.of("hasMatchingPayloadFingerprint", "setSkyProfile", "setBuildingSettings",
                "installTerrainPreview")) assertInlineHandler(client, action);
        MethodSignals earlySend = read(sharedServer).method("sendSettings");
        assertTrue(earlySend.calls("dev/ringworld/net/RingProtocolCapabilities", "supportsRequiredClientbound"));
        assertTrue(earlySend.calls("dev/ringworld/world/RingSkySettings", "get"));
        assertTrue(earlySend.calls("dev/ringworld/net/RingSettingsHandshake", "payloadFor"));
        assertTrue(read("dev/ringworld/net/RingProtocolCapabilities").method("<clinit>").idOwners.containsAll(REQUIRED));

        if (fabric) {
            assertTrue(read(fabricServer).method("registerServer").calls(sharedServer, "register"));
            assertTrue(read(fabricServer).method("sendSettings").calls(sharedServer, "sendSettings"));
            assertTrue(read("dev/ringworld/client/RingWorldClient").method("onInitializeClient").calls(sharedClient, "register"));
            var transport = read("dev/ringworld/client/FabricRingClientPayloadTransport");
            assertTrue(transport.method("receive").calls(
                    "net/fabricmc/fabric/api/client/networking/v1/ClientPlayNetworking", "registerGlobalReceiver"));
            assertTrue(transport.methods.values().stream().anyMatch(method ->
                    method.calls("net/minecraft/client/Minecraft", "isSameThread")
                    && method.calls("net/minecraft/client/Minecraft", "execute")
                    && method.calls("java/util/function/BiConsumer", "accept")));
        } else {
            var transport = read(forgeServer);
            assertTrue(transport.method("register").idOwners.containsAll(REQUIRED));
            assertTrue(transport.method("register").calls(sharedServer, "register"));
            var create = transport.method("create");
            assertEquals(Set.of("dev/ringworld/net/RingAtlasBatchPayload",
                    "dev/ringworld/net/RingAtlasBatchReceipt", "dev/ringworld/net/RingAtlasResumeResult",
                    "dev/ringworld/net/RingAtlasResumePayload", "dev/ringworld/net/RingUltraPayload",
                    "dev/ringworld/net/RingUltraRequest"), transport.method("optional").idOwners);
            assertTrue(create.calls(forgeServer, "optional"));
            var negotiated = transport.method("negotiated");
            assertTrue(negotiated.calls("net/minecraftforge/network/NetworkHooks", "getConnectionData"));
            assertTrue(negotiated.calls("net/minecraftforge/network/ConnectionData", "getChannels"));
            assertTrue(create.calls("net/minecraftforge/network/NetworkRegistry", "acceptMissingOr"));
            var receive = transport.method("receive");
            assertTrue(receive.calls("net/minecraftforge/network/NetworkEvent$Context", "getDirection"));
            assertTrue(receive.calls("net/minecraftforge/network/NetworkEvent$Context", "enqueueWork"));
            assertTrue(receive.calls("dev/ringworld/net/RingPayload$Type", "decode"));
            var bootstrap = read("dev/ringworld/platform/forge/ForgeRingWorldClient");
            assertTrue(bootstrap.method("register").calls(sharedClient, "register"));
            assertTrue(bootstrap.method("registerReceiver").calls(forgeServer, "registerClient"));
        }
    }

    @Test
    void atlasCoordinatorRequiresAndSendsPreviewThroughLoaderTransport() throws Exception {
        ClassSignals coordinator = read("dev/ringworld/server/RingTerrainAtlasServer");
        MethodSignals metadata = coordinator.method("sendMetadata");
        assertNotNull(metadata);
        assertTrue(metadata.idOwners.contains(PREVIEW));
        assertTrue(metadata.calls("dev/ringworld/server/RingTerrainAtlasServer", "sendPreview"));

        MethodSignals send = coordinator.method("sendPreviewPayload");
        assertNotNull(send);
        assertTrue(send.calls(
                "dev/ringworld/server/RingTerrainAtlasServer$PayloadTransport", "send"));

        MethodSignals clear = coordinator.method("clearPlayer");
        assertNotNull(clear);
        assertTrue(clear.calls("dev/ringworld/server/RingTerrainAtlasServer$PreviewJob", "cancel"));

        MethodSignals unload = coordinator.method("unload");
        assertNotNull(unload);
        assertTrue(unload.calls("dev/ringworld/server/RingTerrainAtlasServer$PreviewJob", "cancel"));

        ClassSignals generator = read("dev/ringworld/server/RingTerrainPreviewGenerator");
        MethodSignals capture = generator.method("capture");
        assertNotNull(capture);
        assertTrue(capture.calls("net/minecraft/server/level/ServerChunkCache", "getGenerator"));
        assertFalse(capture.calls("net/minecraft/server/level/ServerChunkCache", "getChunk"));
        assertFalse(capture.calls("net/minecraft/world/level/storage/DimensionDataStorage", "save"));
        MethodSignals isolate = generator.method("isolate");
        assertNotNull(isolate);
        assertTrue(isolate.newTypes.contains(
                "net/minecraft/world/level/levelgen/NoiseBasedChunkGenerator"));
        assertTrue(isolate.calls("dev/ringworld/world/RingWorldGeneratorAccess",
                "ringworld$setGeometry"));
    }

    @Test
    void sharedGamemasterCommandsPersistAndBroadcastSkyProfiles() throws Exception {
        ClassSignals coordinator = read("dev/ringworld/server/RingTerrainAtlasServer");
        MethodSignals registration = coordinator.method("registerCommands");
        assertNotNull(registration);
        assertTrue(registration.constants.containsAll(Set.of(
                "ringworld", "sky", "sun", "backdrop", "style")));

        MethodSignals current = coordinator.method("currentSkyProfile");
        assertNotNull(current);
        assertTrue(current.calls("dev/ringworld/world/RingSkySettings", "get"));

        MethodSignals publish = coordinator.method("publishSkyProfile");
        assertNotNull(publish);
        assertTrue(publish.calls("dev/ringworld/world/RingSkySettings", "setProfile"));
        assertTrue(publish.calls("dev/ringworld/net/RingSkyProfilePayload", "from"));
        assertTrue(publish.idOwners.contains(SKY));
        assertTrue(publish.calls(
                "dev/ringworld/server/RingTerrainAtlasServer$PayloadTransport", "canSend"));
        assertTrue(publish.calls(
                "dev/ringworld/server/RingTerrainAtlasServer$PayloadTransport", "send"));

        MethodSignals sky = coordinator.method("setSkyBackdrop");
        assertNotNull(sky);
        assertTrue(sky.calls("dev/ringworld/server/RingSkyCommandModel", "withBackdrop"));
        MethodSignals sun = coordinator.method("setSunStyle");
        assertNotNull(sun);
        assertTrue(sun.calls("dev/ringworld/server/RingSkyCommandModel", "withLightSource"));
    }

    private static void assertInlineHandler(ClassSignals client, String markerCall) {
        MethodSignals handler = client.methods.values().stream()
                .filter(method -> method.calls.stream().anyMatch(call -> call.name().equals(markerCall)))
                .findFirst().orElseThrow(() -> new AssertionError(
                        "missing shared handler marker " + markerCall));
        assertFalse(handler.calls("net/minecraft/client/Minecraft", "execute"),
                "shared handlers run on the client thread; preserve arrival order for "
                        + markerCall);
    }

    private static ClassSignals read(String internalName) throws Exception {
        try (InputStream input = resource(internalName)) {
            if (input == null) throw new AssertionError("missing class " + internalName);
            ClassSignals result = new ClassSignals();
            new ClassReader(input).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(
                        int access, String name, String descriptor,
                        String signature, String[] exceptions) {
                    MethodSignals method = new MethodSignals();
                    result.methods.put(name, method);
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitFieldInsn(
                                int opcode, String owner, String fieldName, String fieldDescriptor) {
                            if (opcode == Opcodes.GETSTATIC && fieldName.equals("ID")) {
                                method.idOwners.add(owner);
                            }
                        }

                        @Override
                        public void visitTypeInsn(int opcode, String type) {
                            if (opcode == Opcodes.NEW) method.newTypes.add(type);
                        }

                        @Override
                        public void visitLdcInsn(Object value) {
                            if (value instanceof String string) method.constants.add(string);
                        }

                        @Override
                        public void visitMethodInsn(
                                int opcode, String owner, String calledName,
                                String calledDescriptor, boolean isInterface) {
                            method.calls.add(new MethodCall(owner, calledName));
                        }
                    };
                }

            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return result;
        }
    }

    private static InputStream resource(String internalName) {
        return RingProtocolTransportSurfaceTest.class.getClassLoader()
                .getResourceAsStream(internalName + ".class");
    }

    private static boolean isPresent(String internalName) throws Exception {
        try (InputStream input = resource(internalName)) {
            return input != null;
        }
    }

    private record MethodCall(String owner, String name) { }

    private static final class ClassSignals {
        private final Map<String, MethodSignals> methods = new HashMap<>();
        private MethodSignals method(String name) { return methods.get(name); }
    }

    private static final class MethodSignals {
        private final Set<String> idOwners = new HashSet<>();
        private final Set<String> newTypes = new HashSet<>();
        private final Set<String> constants = new HashSet<>();
        private final List<MethodCall> calls = new ArrayList<>();
        private boolean calls(String owner, String name) {
            return calls.contains(new MethodCall(owner, name));
        }
    }
}
