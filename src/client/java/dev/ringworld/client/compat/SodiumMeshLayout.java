package dev.ringworld.client.compat;

import java.io.IOException;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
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

    // Idle EMPTY sections are absent from this renderer's renderable tree.
    static boolean airGraph(ClassLoader loader) {
        try {
            var manager = read(loader, MANAGER);
            var section = read(loader, SECTION);
            String tree = BASE + "tree/RemovableMultiForest";
            String storage = BASE + "storage/SectionStorage";
            var queue = read(loader, BASE + "storage/QueuedSectionStorage");
            return count(unique(manager, "updateSectionInfo"), tree, "remove", "(L" + SECTION + ";)V") == 1
                    && count(unique(manager, "updateSectionInfo"), BASE + "RenderSectionFlags", "isInvisible", "(I)Z") == 1
                    && queueLayout(queue)
                    && airMetadata(read(loader, BASE + "map/ChunkTracker"), read(loader, INFO))
                    && hasField(manager, "renderSections", "L" + storage + ";", true)
                    && count(unique(manager, "onSectionAdded"), storage, "hasSectionConsistent", "(J)Z") == 1
                    && count(unique(manager, "onSectionAdded"), storage, "queuePut", "(JL" + SECTION + ";)V") == 1
                    && count(unique(manager, "onSectionRemoved"), storage, "queueRemove", "(J)L" + SECTION + ";") == 1
                    && api(manager, "onChunkAdded", "(II)V") && api(manager, "onChunkRemoved", "(II)V")
                    && count(unique(manager, "onChunkRemoved"), MANAGER, "onSectionRemoved", "(III)V") == 1
                    && count(unique(manager, "onChunkAdded"), MANAGER, "onSectionAdded", "(III)V") == 1
                    && count(unique(manager, "onSectionRemoved"), MANAGER, "disconnectNeighborNodes",
                            "(L" + SECTION + ";)V") == 1
                    && count(unique(manager, "disconnectNeighborNodes"), SECTION, "getAdjacent", null) == 1
                    && count(unique(manager, "connectNeighborNodes"), MANAGER, "getRenderSection", null) == 1
                    && api(section, "getAdjacentMask", "()I")
                    && hasField(section, "chunkX", "I", true) && hasField(section, "chunkZ", "I", true)
                    && api(section, "getPendingUpdate", "()I")
                    && api(section, "addRunningJob", "(L" + BASE + "compile/executor/ChunkJob;)V");
        } catch (IOException | RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    private static boolean hasField(ClassNode node, String name, String descriptor, boolean immutable) {
        int flags = Opcodes.ACC_FINAL | Opcodes.ACC_STATIC;
        return node.fields.stream().anyMatch(f -> f.name.equals(name) && f.desc.equals(descriptor)
                && (f.access & flags) == (immutable ? Opcodes.ACC_FINAL : 0));
    }

    // The bridge copies the removal set before dispatch. A list with
    // repeated coordinates would invalidate the resident-column count.
    static boolean airMetadata(ClassNode tracker, ClassNode info) {
        String set = "Lit/unimi/dsi/fastutil/longs/LongSet;";
        int flags = Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL;
        return hasField(tracker, "unloadQueue", set, true) && hasField(tracker, "loadQueue", set, true)
                && info.fields.stream().anyMatch(f -> f.name.equals("EMPTY") && f.desc.equals("L" + INFO + ";")
                && (f.access & flags) == flags);
    }

    static boolean queueLayout(ClassNode queue) {
        String table = "Lit/unimi/dsi/fastutil/longs/Long2ReferenceMap;";
        return hasField(queue, "sections", table, true) && hasField(queue, "queuedPuts", table, true)
                && hasField(queue, "queuedRemovals", "Lit/unimi/dsi/fastutil/longs/LongSet;", true)
                && hasField(queue, "isQueueing", "Z", false)
                && api(queue, "startSafeReadPhase", "()V") && api(queue, "endSafeReadPhase", "()V");
    }

    static boolean supports(ClassLoader loader) {
        try {
            var tracker = read(loader, BASE + "map/ChunkTracker");
            var manager = read(loader, MANAGER);
            var section = read(loader, SECTION);
            var region = read(loader, REGION);
            var keys = read(loader, REGION + "Manager");
            var renderer = read(loader, "net/caffeinemc/mods/sodium/client/render/SodiumWorldRenderer");
            var events = unique(tracker, "forEachEvent");
            var add = unique(manager, "onSectionAdded");
            return RingOptionalRenderMixins.supportsChart(tracker)
                    && RingOptionalRenderMixins.supportsChartCull(manager)
                    && api(tracker, "getReadyChunks", "()Lit/unimi/dsi/fastutil/longs/LongCollection;")
                    && dispatchOrder(events, tracker.name) && frameOrder(renderer)
                    && axisMask(unique(section, "<init>"), "getChunkX")
                    && axisMask(unique(section, "<init>"), "getChunkZ")
                    && api(section, "getChunkX", "()I") && api(section, "getChunkY", "()I")
                    && api(section, "getChunkZ", "()I") && api(section, "consumeFade", "()Z")
                    && api(section, "isInvisible", "()Z") && api(section, "isBuilt", "()Z")
                    && api(section, "setPendingUpdate", "(IJ)V") && api(section, "setInfo", "(L" + INFO + ";)I")
                    && api(manager, "beforeSectionUpdates", "()V") && api(manager, "onSectionAdded", "(III)V")
                    && count(add, "net/minecraft/world/level/chunk/LevelChunkSection", "hasOnlyAir", "()Z") == 1
                    && count(add, MANAGER, "updateSectionInfo", "(L" + SECTION + ";L" + INFO + ";)I") == 1
                    && count(add, REGION, "addSection", "(L" + SECTION + ";)V") == 1
                    && count(add, SECTION, "setPendingUpdate", "(IJ)V") == 1 && initialBuild(add)
                    && api(region, "addSection", "(L" + SECTION + ";)V")
                    && api(region, "removeSection", "(L" + SECTION + ";)V")
                    && api(region, "getChunkX", "()I") && api(region, "getChunkZ", "()I")
                    && api(region, "getX", "()I") && api(region, "getZ", "()I")
                    && count(unique(region, "removeSection"), BASE + "data/SectionRenderDataStorage",
                            "removeData", "(I)V") == 1
                    && count(unique(region, "key"), "net/minecraft/core/SectionPos", "asLong", "(III)J") == 1
                    && regionShift(unique(region, "<clinit>"), "REGION_WIDTH_SH")
                    && regionShift(unique(region, "<clinit>"), "REGION_LENGTH_SH")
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

    private static AbstractInsnNode prior(AbstractInsnNode insn) {
        if (insn == null) return null;
        do { insn = insn.getPrevious(); } while (insn != null && insn.getOpcode() < 0);
        return insn;
    }

    private static boolean literal(AbstractInsnNode insn, int value) {
        return insn instanceof IntInsnNode i && i.getOpcode() == Opcodes.BIPUSH && i.operand == value;
    }

    static boolean initialBuild(MethodNode m) {
        for (var i : m.instructions) {
            if (i instanceof MethodInsnNode call && call.owner.equals(SECTION) && call.name.equals("setPendingUpdate")) {
                var timer = prior(i);
                return timer instanceof FieldInsnNode f && f.name.equals("lastFrameAtTime") && f.desc.equals("J")
                        && prior(timer) instanceof VarInsnNode load && load.var == 0
                        && literal(prior(load), SodiumMeshBridge.INITIAL_BUILD);
            }
        }
        return false;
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

    private static boolean axisMask(MethodNode m, String axis) {
        if (m != null) for (var i : m.instructions) {
            if (i.getOpcode() == Opcodes.IAND && literal(prior(i), 7)
                    && prior(prior(i)) instanceof MethodInsnNode call && call.name.equals(axis)) return true;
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

    private static boolean frameOrder(ClassNode renderer) {
        var setup = unique(renderer, "setupTerrain");
        if (setup == null || unique(renderer, "loadLevel") == null || unique(renderer, "deleteRendererState") == null
                || unique(renderer, "reload") == null || unique(renderer, "unloadLevel") == null) return false;
        int stage = 0;
        for (var insn : setup.instructions) {
            if (insn instanceof VarInsnNode v && v.var == 5 && v.getOpcode() == Opcodes.ILOAD) return stage == 3;
            if (!(insn instanceof MethodInsnNode call)) continue;
            if (stage == 0 && call.name.equals("processChunkEvents")) stage++;
            else if (stage == 1 && call.name.equals("reload")) stage++;
            else if (stage == 2 && call.owner.equals("net/minecraft/util/profiling/Profiler")
                    && call.name.equals("get")) stage++;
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
