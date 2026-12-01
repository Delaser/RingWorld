package dev.ringworld.client.compat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarFile;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import static org.junit.jupiter.api.Assertions.*;

class PinnedShaderSourcesTest {
    @ParameterizedTest
    @ValueSource(strings = {"sodium", "embeddium"})
    void patchesNativeTerrainStagesAfterTheirOwnDecoders(String loader) throws IOException {
        try (var jar = new JarFile(System.getProperty("ringworld.shader." + loader))) {
            for (String extension : List.of("vsh", "fsh")) {
                String path = "blocks/block_layer_opaque." + extension;
                String source = new String(jar.getInputStream(jar.getJarEntry("assets/sodium/shaders/" + path))
                        .readAllBytes(), StandardCharsets.UTF_8);
                var id = new ResourceLocation("sodium", path);
                String patched = LegacyTerrainShaders.sodium(id, source);
                var output = Path.of(System.getProperty("ringworld.shader.output"));
                Files.writeString(output.resolve(loader + "." + extension), patched, StandardCharsets.UTF_8);
                int decode = patched.indexOf("_vert_position + translation;");
                if (extension.equals("vsh")) {
                    int distances = patched.indexOf("vec2(length(position.xz), length(position))");
                    assertTrue(decode >= 0 && distances > decode);
                    assertTrue(patched.indexOf("position = ringworldProjectLocal(position)") > distances);
                } else {
                    int fog = patched.indexOf("fragColor = _linearFog");
                    assertTrue(fog >= 0 && patched.indexOf("RingWorldLegacyProxyDrawn > 0.5", fog) > fog);
                }
                assertSame(patched, LegacyTerrainShaders.sodium(id, patched));
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"iris", "oculus"})
    void wrapsBothTheFallbackShaderAndThePackTransformerDecoder(String loader) throws IOException {
        try (var jar = new JarFile(System.getProperty("ringworld.shader." + loader))) {
            for (String target : List.of("SodiumTerrainPipeline", "transform/transformer/SodiumTransformer")) {
                var entry = jar.getJarEntry("net/irisshaders/iris/pipeline/" + target + ".class");
                List<String> decoders = new ArrayList<>();
                new ClassReader(jar.getInputStream(entry)).accept(new ClassVisitor(Opcodes.ASM9) {
                    @Override public MethodVisitor visitMethod(int access, String name, String desc,
                                                              String signature, String[] exceptions) {
                        return new MethodVisitor(Opcodes.ASM9) {
                            @Override public void visitLdcInsn(Object value) {
                                if (value instanceof String text && text.contains("vec4 getVertexPosition()"))
                                    decoders.add(text);
                            }
                        };
                    }
                }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                assertFalse(decoders.isEmpty(), target);
                for (String source : decoders) {
                    String patched = LegacyTerrainShaders.iris(source);
                    assertTrue(patched.contains("vec4(ringworldProjectLocal(local.xyz), local.w)"));
                    assertTrue(patched.contains("vec4 local = vec4(_vert_position + u_RegionOffset"));
                    assertSame(patched, LegacyTerrainShaders.iris(patched));
                }
            }
        }
    }
}
