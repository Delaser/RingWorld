package dev.ringworld.client.compat;

import java.io.IOException;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/** All mesh adapters must agree on storage, ordering and registration. */
final class SodiumMeshLayout {
    private static final String BASE = "net/caffeinemc/mods/sodium/client/render/chunk/";
    private static final String REGION = BASE + "region/RenderRegion";
    private static final String SECTION = BASE + "RenderSection";
    private static final String INFO = BASE + "data/BuiltSectionInfo";
    private static final String MANAGER = BASE + "RenderSectionManager";

    static boolean supports(ClassLoader loader) {
        try {
            var tracker = read(loader, BASE + "map/ChunkTracker");
            var manager = read(loader, MANAGER);
            var section = read(loader, SECTION);
            var region = read(loader, REGION);
            var keys = read(loader, REGION + "Manager");
            var events = unique(tracker, "forEachEvent");
            var add = unique(manager, "onSectionAdded");
            return RingOptionalRenderMixins.supportsChart(tracker)
                    && RingOptionalRenderMixins.supportsChartCull(manager)
                    && api(tracker, "getReadyChunks", "()Lit/unimi/dsi/fastutil/longs/LongCollection;")
                    && events != null && count(events, tracker.name, "forEachChunk", null) == 2
                    && api(section, "getChunkX", "()I") && api(section, "getChunkY", "()I")
                    && api(section, "getChunkZ", "()I") && api(section, "consumeFade", "()Z")
                    && api(section, "isInvisible", "()Z") && api(section, "isBuilt", "()Z")
                    && api(section, "setPendingUpdate", "(IJ)V") && api(section, "setInfo", "(L" + INFO + ";)I")
                    && api(manager, "beforeSectionUpdates", "()V") && api(manager, "onSectionAdded", "(III)V")
                    && count(add, "net/minecraft/world/level/chunk/LevelChunkSection", "hasOnlyAir", "()Z") == 1
                    && count(add, MANAGER, "updateSectionInfo", "(L" + SECTION + ";L" + INFO + ";)I") == 1
                    && count(add, SECTION, "setPendingUpdate", "(IJ)V") == 1 && constant(add, 8)
                    && api(region, "addSection", "(L" + SECTION + ";)V")
                    && api(region, "removeSection", "(L" + SECTION + ";)V")
                    && api(region, "getChunkX", "()I") && api(region, "getChunkZ", "()I")
                    && api(region, "getX", "()I") && api(region, "getZ", "()I")
                    && count(unique(region, "removeSection"), BASE + "data/SectionRenderDataStorage",
                            "removeData", "(I)V") == 1
                    && count(unique(region, "key"), "net/minecraft/core/SectionPos", "asLong", "(III)J") == 1
                    && constant(unique(region, "<clinit>"), 7) && constant(unique(region, "<clinit>"), 8)
                    && count(unique(keys, "create"), REGION, "key", "(III)J") == 1
                    && count(unique(keys, "getForChunk"), REGION, "key", "(III)J") == 1;
        } catch (IOException | IllegalArgumentException unsupported) {
            return false;
        }
    }

    private static ClassNode read(ClassLoader loader, String name) throws IOException {
        try (var stream = loader.getResourceAsStream(name + ".class")) {
            if (stream == null) throw new IOException(name);
            var node = new ClassNode();
            new ClassReader(stream).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }

    private static MethodNode unique(ClassNode owner, String name) {
        var methods = owner.methods.stream().filter(m -> m.name.equals(name)).toList();
        return methods.size() == 1 ? methods.getFirst() : null;
    }

    private static boolean api(ClassNode owner, String name, String descriptor) {
        var m = unique(owner, name);
        return m != null && m.desc.equals(descriptor)
                && (m.access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC)) == Opcodes.ACC_PUBLIC;
    }

    private static boolean constant(MethodNode m, int value) {
        if (m != null) for (var insn : m.instructions) {
            if (insn instanceof IntInsnNode i && i.getOpcode() == Opcodes.BIPUSH && i.operand == value) return true;
        }
        return false;
    }

    private static int count(MethodNode m, String owner, String name, String descriptor) {
        int n = 0;
        if (m != null) for (var insn : m.instructions) {
            if (insn instanceof MethodInsnNode call && call.owner.equals(owner) && call.name.equals(name)
                    && (descriptor == null || call.desc.equals(descriptor))) n++;
        }
        return n;
    }
}
