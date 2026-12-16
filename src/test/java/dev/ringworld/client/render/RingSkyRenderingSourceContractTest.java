package dev.ringworld.client.render;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Exact 1.20.1 descriptor and source-policy guard for the profile sky hook. */
class RingSkyRenderingSourceContractTest {
    private static final String RENDER_SKY_DESCRIPTOR =
            "(Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;FLnet/minecraft/client/Camera;"
                    + "ZLjava/lang/Runnable;)V";
    private static final Path ROOT = findProjectRoot();

    @Test
    void mappedMinecraftTargetHasReviewedRenderSkyDescriptor() throws IOException {
        AtomicBoolean found = new AtomicBoolean();
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(
                "net/minecraft/client/renderer/LevelRenderer.class")) {
            if (input == null) throw new AssertionError("mapped LevelRenderer bytecode unavailable");
            new ClassReader(input).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(
                        int access, String name, String descriptor,
                        String signature, String[] exceptions) {
                    if (name.equals("renderSky") && descriptor.equals(RENDER_SKY_DESCRIPTOR)) {
                        found.set(true);
                    }
                    return null;
                }
            }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        assertTrue(found.get(), "official 1.20.1 renderSky descriptor changed");
    }

    @Test
    void skyHookKeepsProfilePolicyAndRingBeforeSelectedSun() throws IOException {
        String source = Files.readString(ROOT.resolve(
                "src/client/java/dev/ringworld/client/mixin/SkyRenderingMixin.java"))
                .replace("\r\n", "\n");

        assertTrue(source.contains("method = \"renderSky(Lcom/mojang/blaze3d/vertex/PoseStack;"));
        assertTrue(source.contains("RingGeometry geometry = ClientRingState.geometry()"));
        assertTrue(source.contains("ClientRingState.skyProfile()"));
        assertTrue(source.contains("RingSkyCycle.starBrightness("));
        assertTrue(source.contains("RingSkyCycle.starFieldAngleRadians("));
        assertTrue(source.contains("RingSkyCycle.FIXED_SUN_ANGLE_RADIANS"));
        assertTrue(source.contains("profile.lightSource().halfWidth()"));
        assertTrue(source.contains("RingSkyCycle.sunAlphaScale(profile)"));
        assertTrue(source.contains("profile.lightSource() == RingSkyProfile.LightSource.NONE"));
        assertFalse(source.contains("MOON_LOCATION"));

        int upper = source.indexOf("skyBuffer.drawWithShader(");
        int lower = source.indexOf("darkBuffer.drawWithShader(");
        int ring = source.indexOf("RingSurfaceTextureRenderer.render(view");
        int selectedSun = source.indexOf("RenderSystem.setShaderTexture(0, SUN_LOCATION)");
        assertTrue(upper < 0 && lower < 0, "flat sky discs must not restore a horizontal horizon");
        assertTrue(ring >= 0 && selectedSun > ring, "ring proxy must precede selected sun");
    }

    @Test
    void cloudFogUsesTheUnscaledVertexWithTheLegacyModelView() throws IOException {
        var path = ROOT.resolve("src/client/resources/assets/ringworld/shaders/core/ring_clouds.vsh");
        String source = Files.readString(path);
        assertTrue(source.contains("vertexDistance = fog_distance(ModelViewMat, Position, FogShape);"),
                "The 1.20.1 fog helper applies the cloud scale and translation itself");
    }

    @Test
    void cloudShaderBlendsFoggedTexelsOverTheRing() throws IOException {
        // ShaderInstance.apply restores the JSON blend state, including in the cloud colour pass.
        var path = ROOT.resolve("src/client/resources/assets/ringworld/shaders/core/ring_clouds.json");
        var blend = JsonParser.parseString(Files.readString(path)).getAsJsonObject().getAsJsonObject("blend");
        assertEquals("add", blend.get("func").getAsString());
        assertEquals("srcalpha", blend.get("srcrgb").getAsString());
        assertEquals("1-srcalpha", blend.get("dstrgb").getAsString());
    }

    @Test
    void starShaderPreservesTheRingBehindBlackSunTexels() throws IOException {
        var path = ROOT.resolve("src/client/resources/assets/ringworld/shaders/core/ring_star.json");
        var blend = JsonParser.parseString(Files.readString(path)).getAsJsonObject().getAsJsonObject("blend");
        assertEquals("add", blend.get("func").getAsString());
        assertEquals("srcalpha", blend.get("srcrgb").getAsString());
        assertEquals("one", blend.get("dstrgb").getAsString());
        assertEquals("one", blend.get("srcalpha").getAsString());
        assertEquals("zero", blend.get("dstalpha").getAsString());
    }

    private static Path findProjectRoot() {
        Path candidate = Path.of("").toAbsolutePath();
        while (candidate != null) {
            if (Files.isDirectory(candidate.resolve(Path.of("src", "client", "java")))) {
                return candidate;
            }
            candidate = candidate.getParent();
        }
        throw new IllegalStateException("RingWorld project root is unavailable");
    }
}
