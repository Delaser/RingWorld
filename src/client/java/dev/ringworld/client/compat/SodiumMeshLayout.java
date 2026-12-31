package dev.ringworld.client.compat;

import java.io.IOException;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/** All mesh adapters must agree on storage, ordering and registration. */
final class SodiumMeshLayout {
    private static final String BASE = "me/jellysquid/mods/sodium/client/render/chunk/";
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
            var renderer = read(loader, "me/jellysquid/mods/sodium/client/render/SodiumWorldRenderer");
            var events = unique(tracker, "forEachEvent");
            var add = unique(manager, "onSectionAdded");
            var update = unique(manager, "updateSectionInfo");
            var frame = unique(renderer, "setupTerrain");
            return RingOptionalRenderMixins.supportsChart(tracker)
                    && api(tracker, "getReadyChunks", "()Lit/unimi/dsi/fastutil/longs/LongCollection;")
                    && dispatchOrder(events, tracker.name)
                    && frame != null && frame.desc.endsWith("/viewport/Viewport;IZZ)V")
                    && transfersBeforeBuild(frame, renderer.name)
                    && count(unique(renderer, "processChunkEvents"), tracker.name, "forEachEvent", null) == 1
                    && api(renderer, "reload", "()V") && unique(renderer, "setWorld") != null
                    && api(section, "getChunkX", "()I") && api(section, "getChunkY", "()I")
                    && api(section, "getChunkZ", "()I") && api(section, "isBuilt", "()Z")
                    && api(section, "setInfo", "(L" + INFO + ";)V")
                    && manager.fields.stream().anyMatch(field -> field.name.equals("world")
                        && isClientLevel(field.desc))
                    && update != null && update.desc.equals("(L" + SECTION + ";L" + INFO + ";)V")
                    && add != null && add.desc.equals("(III)V")
                    && count(add, REGION, "addSection", "(L" + SECTION + ";)V") == 1
                    && count(add, SECTION, "setPendingUpdate", "(L" + BASE + "ChunkUpdateType;)V") == 1
                    && api(region, "getChunkX", "()I") && api(region, "getChunkZ", "()I")
                    && regionShift(unique(region, "<clinit>"), "REGION_WIDTH_SH")
                    && regionShift(unique(region, "<clinit>"), "REGION_LENGTH_SH")
                    && count(unique(region, "removeSection"), BASE + "data/SectionRenderDataStorage",
                            "removeMeshes", "(I)V") == 1
                    && count(unique(keys, "create"), REGION, "key", "(III)J") == 1
                    && loader.getResource("com/llamalad7/mixinextras/injector/wrapoperation/WrapOperation.class") != null;
        } catch (IOException | RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    // Only the Embeddium layout with ordinary section adjacency and explicit
    // mesh-appender events can reuse idle nodes. Other renderers keep the bridge.
    static boolean airGraph(ClassLoader loader) {
        try {
            var manager = read(loader, MANAGER);
            var section = read(loader, SECTION);
            var event = read(loader, "org/embeddedt/embeddium/api/ChunkMeshEvent");
            var post = unique(event, "post");
            return post != null && (post.access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC)) == 9
                    && post.desc.equals("(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/SectionPos;)Ljava/util/List;")
                    && count(unique(manager, "onSectionAdded"), event.name, "post", post.desc) == 1
                    && manager.fields.stream().anyMatch(f -> f.name.equals("sectionByPosition")
                            && f.desc.equals("Lit/unimi/dsi/fastutil/longs/Long2ReferenceMap;"))
                    && api(manager, "onChunkAdded", "(II)V") && api(manager, "onChunkRemoved", "(II)V")
                    && api(manager, "scheduleRebuild", "(IIIZ)V")
                    && count(unique(manager, "onChunkRemoved"), MANAGER, "onSectionRemoved", "(III)V") == 1
                    && count(unique(manager, "onChunkAdded"), MANAGER, "onSectionAdded", "(III)V") == 1
                    && count(unique(manager, "onSectionRemoved"), MANAGER, "disconnectNeighborNodes",
                            "(L" + SECTION + ";)V") == 1
                    && count(unique(manager, "disconnectNeighborNodes"), SECTION, "getAdjacent", null) == 1
                    && count(unique(manager, "connectNeighborNodes"), MANAGER, "getRenderSection", null) == 1
                    && api(section, "getAdjacentMask", "()I")
                    && api(section, "getLastSubmittedFrame", "()I")
                    && api(section, "setBuildCancellationToken", "(Lme/jellysquid/mods/sodium/client/util/task/CancellationToken;)V")
                    && section.fields.stream().filter(f -> (f.name.equals("chunkX") || f.name.equals("chunkZ"))
                        && f.desc.equals("I") && (f.access & (Opcodes.ACC_FINAL | Opcodes.ACC_STATIC)) == Opcodes.ACC_FINAL)
                        .count() == 2
                    && api(section, "getPendingUpdate", "()L" + BASE + "ChunkUpdateType;")
                    && api(section, "getRegion", "()L" + REGION + ";")
                    && api(section, "getBuildCancellationToken", "()Lme/jellysquid/mods/sodium/client/util/task/CancellationToken;");
        } catch (IOException | RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    static boolean isClientLevel(String descriptor) {
        return descriptor.equals("Lnet/minecraft/client/multiplayer/ClientLevel;")
                || descriptor.equals("Lnet/minecraft/class_638;");
    }

    // Consume the one-shot handoff before the first load of the immediate
    // flag. Sodium omits Embeddium's optional task drain between these calls.
    static boolean transfersBeforeBuild(MethodNode method, String renderer) {
        if ((method.access & Opcodes.ACC_STATIC) != 0) return false;
        int stage = 0;
        for (var i : method.instructions) {
            if (i instanceof VarInsnNode v && v.var == 5 && v.getOpcode() == Opcodes.ILOAD && stage < 4) {
                if (stage != 2) return false;
                stage = 3;
            }
            if (!(i instanceof MethodInsnNode call)) continue;
            if (call.owner.equals(renderer) && call.name.equals("processChunkEvents")) {
                if (stage != 0) return false;
                stage = 1;
            } else if (call.owner.equals(renderer) && call.name.equals("reload")) {
                if (stage != 1) return false;
                stage = 2;
            } else if (call.owner.equals(MANAGER) && call.name.equals("updateChunks")) {
                if (stage != 3 || !call.desc.equals("(Z)V") || !(prior(i) instanceof VarInsnNode load)
                        || load.var != 5 || load.getOpcode() != Opcodes.ILOAD) return false;
                stage = 4;
            }
        }
        return stage == 4;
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
        return methods.size() == 1 ? methods.get(0) : null;
    }

    private static boolean api(ClassNode owner, String name, String descriptor) {
        var m = unique(owner, name);
        return m != null && m.desc.equals(descriptor)
                && (m.access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC)) == Opcodes.ACC_PUBLIC;
    }

    private static AbstractInsnNode prior(AbstractInsnNode insn) {
        if (insn == null) return null;
        do { insn = insn.getPrevious(); } while (insn != null && insn.getOpcode() < 0);
        return insn;
    }

    private static boolean literal(AbstractInsnNode insn, int value) {
        return insn instanceof IntInsnNode i && i.getOpcode() == Opcodes.BIPUSH && i.operand == value;
    }

    static boolean regionShift(MethodNode m, String field) {
        if (m != null) for (var i : m.instructions) {
            if (i instanceof FieldInsnNode f && f.name.equals(field) && f.getOpcode() == Opcodes.PUTSTATIC) {
                return prior(i) instanceof MethodInsnNode call && call.owner.equals("java/lang/Integer")
                        && call.name.equals("bitCount") && literal(prior(call), 7);
            }
        }
        return false;
    }

    private static boolean dispatchOrder(MethodNode m, String tracker) {
        if (m == null) return false;
        int n = 0;
        for (var i : m.instructions) {
            if (i instanceof MethodInsnNode call && call.owner.equals(tracker) && call.name.equals("forEachChunk")) {
                if (!call.desc.equals("(Lit/unimi/dsi/fastutil/longs/LongCollection;L" + tracker + "$ChunkEventHandler;)V")
                        || !(prior(prior(i)) instanceof FieldInsnNode field)
                        || !field.name.equals(n == 0 ? "unloadQueue" : "loadQueue")) return false;
                ++n;
            }
        }
        return n == 2;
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
