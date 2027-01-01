package dev.ringworld.client.render;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;

import static org.junit.jupiter.api.Assertions.*;

/** Iris is compile-only. Verify the registration without loading the optional renderer. */
final class IrisFrameBindingTest {
    @Test
    void projectionAndCoverageBelongToTheWorldFrame() throws IOException {
        String path = "dev/ringworld/client/mixin/compat/IrisPhaseUniforms.class";
        var node = new ClassNode(Opcodes.ASM9);
        try (var bytes = getClass().getClassLoader().getResourceAsStream(path)) {
            assertNotNull(bytes, path);
            new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        var handler = node.methods.stream().filter(m -> m.name.equals("ringworld$register"))
                .findFirst().orElseThrow();
        var inject = Stream.concat(annotations(handler.visibleAnnotations), annotations(handler.invisibleAnnotations))
                .filter(a -> a.desc.equals("Lorg/spongepowered/asm/mixin/injection/Inject;"))
                .findFirst().orElseThrow();
        assertEquals(List.of("addNonDynamicUniforms"), inject.values.get(inject.values.indexOf("method") + 1),
                "Iris world terrain does not evaluate DrawUniforms suppliers");

        var vectors = new ArrayList<String>();
        String frequency = null;
        String name = null;
        for (var instruction : handler.instructions) {
            if (instruction instanceof FieldInsnNode field && field.owner.endsWith("/UniformUpdateFrequency")) {
                frequency = field.name;
            }
            if (instruction instanceof LdcInsnNode literal && literal.cst instanceof String text) name = text;
            if (instruction instanceof MethodInsnNode call && call.name.equals("uniform4f")) {
                assertEquals("net/irisshaders/iris/gl/uniform/UniformHolder", call.owner);
                assertEquals("PER_FRAME", frequency);
                vectors.add(name);
                frequency = name = null;
            }
        }
        assertEquals(List.of("ringworldPackLayout", "ringworldPackDistortion", "ringworldCoverageRange"), vectors);
    }

    @Test
    void legacyProgramStillReceivesTheSameCoverageVector() throws IOException {
        var node = new ClassNode(Opcodes.ASM9);
        try (var bytes = getClass().getClassLoader().getResourceAsStream(
                "dev/ringworld/client/mixin/compat/IrisPackProjectionUniforms.class")) {
            assertNotNull(bytes);
            new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        var view = node.methods.stream().filter(m -> m.name.equals("ringworld$view")).findFirst().orElseThrow();
        var vectors = new ArrayList<String>();
        var dependencies = new ArrayList<String>();
        for (var instruction : view.instructions) {
            if (instruction instanceof LdcInsnNode literal && literal.cst instanceof String text) vectors.add(text);
            if (instruction instanceof MethodInsnNode call) dependencies.add(call.name);
        }
        assertTrue(vectors.contains("ringworldCoverageRange"));
        assertTrue(dependencies.containsAll(List.of("awaitingLitTerrain", "completeSurfaceReady",
                "liveFadeStartBlocks", "liveFadeEndBlocks", "glUniform4f")));
    }

    @Test
    void phaseDrawSelectsAPipelineByActualTextureFormat() throws IOException {
        var node = new ClassNode(Opcodes.ASM9);
        try (var bytes = getClass().getClassLoader().getResourceAsStream(
                "dev/ringworld/client/render/RingSurfaceGpu.class")) {
            assertNotNull(bytes);
            new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        var draw = node.methods.stream().filter(m -> m.name.equals("drawNow")).findFirst().orElseThrow();
        var calls = new ArrayList<String>();
        for (var instruction : draw.instructions) {
            if (instruction instanceof MethodInsnNode call) calls.add(call.name);
        }
        assertTrue(calls.indexOf("litColor") >= 0);
        assertTrue(calls.indexOf("litColor") < calls.indexOf("getFormat"));
        assertTrue(calls.indexOf("getFormat") < calls.indexOf("pipelineFor"));
        assertTrue(calls.indexOf("pipelineFor") < calls.indexOf("setPipeline"));
    }

    private static Stream<AnnotationNode> annotations(List<AnnotationNode> list) {
        return list == null ? Stream.empty() : list.stream();
    }
}
