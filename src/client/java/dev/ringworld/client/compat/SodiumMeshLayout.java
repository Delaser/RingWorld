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
            return count(unique(manager, "updateSectionInfo"), tree, "remove", "(L" + SECTION + ";)V") == 1
                    && count(unique(manager, "updateSectionInfo"), BASE + "RenderSectionFlags", "needsRender", "(I)Z") == 1
                    && manager.fields.stream().anyMatch(f -> f.name.equals("sectionByPosition")
                            && f.desc.equals("Lit/unimi/dsi/fastutil/longs/Long2ReferenceMap;"))
                    && api(manager, "onChunkAdded", "(II)V") && api(manager, "onChunkRemoved", "(II)V")
                    && count(unique(manager, "onChunkRemoved"), MANAGER, "onSectionRemoved", "(III)V") == 1
                    && count(unique(manager, "onChunkAdded"), MANAGER, "onSectionAdded", "(III)V") == 1
                    && count(unique(manager, "onSectionRemoved"), MANAGER, "disconnectNeighborNodes",
                            "(L" + SECTION + ";)V") == 1
                    && count(unique(manager, "disconnectNeighborNodes"), SECTION, "getAdjacent", null) == 1
                    && count(unique(manager, "connectNeighborNodes"), MANAGER, "getRenderSection", null) == 1
                    && api(section, "getAdjacentMask", "()I")
                    && api(section, "getLastSubmittedFrame", "()I")
                    && api(section, "setRunningJob", "(Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/executor/ChunkJob;)V")
                    && section.fields.stream().filter(f -> (f.name.equals("chunkX") || f.name.equals("chunkZ"))
                        && f.desc.equals("I") && (f.access & (Opcodes.ACC_FINAL | Opcodes.ACC_STATIC)) == Opcodes.ACC_FINAL)
                        .count() == 2
                    && api(section, "getPendingUpdate", "()I")
                    && api(section, "getRegion", "()L" + REGION + ";")
                    && api(section, "getRunningJob", "()L" + BASE + "compile/executor/ChunkJob;");
        } catch (IOException | RuntimeException | LinkageError unavailable) {
            return false;
        }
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
            return RingRendererMixinPlugin.supportsChart(tracker)
                    && api(tracker, "getReadyChunks", "()Lit/unimi/dsi/fastutil/longs/LongCollection;")
                    && dispatchOrder(events, tracker.name) && frameOrder(renderer)
                    && axisMask(unique(section, "<init>"), "getChunkX")
                    && axisMask(unique(section, "<init>"), "getChunkZ")
                    && api(section, "getChunkX", "()I") && api(section, "getChunkY", "()I")
                    && api(section, "getChunkZ", "()I")
                    && api(section, "getFlags", "()I") && api(section, "isBuilt", "()Z")
                    && api(section, "setPendingUpdate", "(IJ)V") && api(section, "setInfo", "(L" + INFO + ";)Z")
                    && api(manager, "beforeSectionUpdates", "()V") && api(manager, "onSectionAdded", "(III)V")
                    && manager.fields.stream().anyMatch(f -> f.name.equals("lastFrameAtTime") && f.desc.equals("J"))
                    && manager.fields.stream().anyMatch(f -> f.name.equals("level") && level(f.desc))
                    && count(add, "net/minecraft/world/level/chunk/LevelChunkSection", "hasOnlyAir", "()Z")
                        + count(add, "net/minecraft/class_2826", "method_38292", "()Z") == 1
                    && count(add, MANAGER, "updateSectionInfo", "(L" + SECTION + ";L" + INFO + ";)Z") == 1
                    && count(add, REGION, "addSection", "(L" + SECTION + ";)V") == 1
                    && count(add, SECTION, "setPendingUpdate", "(IJ)V") == 1 && initialBuild(add)
                    && api(region, "addSection", "(L" + SECTION + ";)V")
                    && api(region, "removeSection", "(L" + SECTION + ";)V")
                    && api(region, "getChunkX", "()I") && api(region, "getChunkZ", "()I")
                    && api(region, "getX", "()I") && api(region, "getZ", "()I")
                    && count(unique(region, "removeSection"), BASE + "data/SectionRenderDataStorage",
                            "removeData", "(I)V") == 1
                    && count(unique(region, "key"), "net/minecraft/core/SectionPos", "asLong", "(III)J")
                        + count(unique(region, "key"), "net/minecraft/class_4076", "method_18685", "(III)J") == 1
                    && regionShift(unique(region, "<clinit>"), "REGION_WIDTH_SH")
                    && regionShift(unique(region, "<clinit>"), "REGION_LENGTH_SH")
                    && count(unique(keys, "create"), REGION, "key", "(III)J") == 1
                    && unique(keys, "getForChunk") == null
                    && count(unique(renderer, "processChunkEvents"), tracker.name, "forEachEvent", null) == 1;
        } catch (IOException | RuntimeException | LinkageError unsupported) {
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

    private static boolean level(String desc) {
        return desc.equals("Lnet/minecraft/client/multiplayer/ClientLevel;") || desc.equals("Lnet/minecraft/class_638;");
    }

    private static boolean frameOrder(ClassNode renderer) {
        var setup = unique(renderer, "setupTerrain");
        return setup != null && setup.desc.endsWith("/viewport/Viewport;ZZ)V")
                && renderer.fields.stream().anyMatch(f -> f.name.equals("level") && level(f.desc))
                && api(renderer, "reload", "()V") && unique(renderer, "setLevel") != null
                && transfersBeforeBuild(setup, renderer.name);
    }

    // The first immediate-flag load must come after both event processing
    // and reload. Only the installed batch may suppress the extra pass.
    static boolean transfersBeforeBuild(MethodNode setup, String renderer) {
        if ((setup.access & Opcodes.ACC_STATIC) != 0) return false;
        int stage = 0;
        for (var insn : setup.instructions) {
            if (insn instanceof VarInsnNode v && v.var == 4 && v.getOpcode() == Opcodes.ILOAD && stage < 3) {
                if (stage != 2) return false;
                stage = 3;
            }
            if (!(insn instanceof MethodInsnNode call)) continue;
            if (call.owner.equals(renderer) && call.name.equals("processChunkEvents")) {
                if (stage != 0) return false;
                stage = 1;
            } else if (call.owner.equals(renderer) && call.name.equals("reload")) {
                if (stage != 1) return false;
                stage = 2;
            } else if (call.owner.equals(MANAGER) && call.name.equals("updateChunks")) {
                if (stage != 3 || !call.desc.equals("(Z)V") || !(prior(insn) instanceof VarInsnNode load)
                        || load.var != 4 || load.getOpcode() != Opcodes.ILOAD) return false;
                stage = 4;
            }
        }
        return stage == 4;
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
