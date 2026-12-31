package dev.ringworld.client.compat;

import java.util.List;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.service.MixinService;
import java.io.IOException;
import java.util.Set;
import dev.ringworld.platform.FlywheelVersion;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Optional renderer adapters do not load foreign classes during discovery. */
public final class RingOptionalRenderMixins implements IMixinConfigPlugin {
    /** Skip the adapter if the owner switches to a different interpolation layout. */
    static boolean hasFlightHistory(ClassNode type) {
        if (type == null) return false;
        int writable = 0;
        for (var field : type.fields) {
            if ((field.access & (Opcodes.ACC_STATIC | Opcodes.ACC_FINAL)) != 0) continue;
            if (field.desc.equals("I") && field.name.equals("interpolationSteps")) writable++;
            if (field.desc.equals("D")) {
                switch (field.name) {
                    case "x", "z", "lastX", "lastY", "lastZ", "secondLastX", "secondLastY", "secondLastZ" -> writable++;
                }
            }
        }
        return writable == 9;
    }

    public void onLoad(String mixinPackage) { }
    public String getRefMapperConfig() { return null; }
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.contains(".EmbeddiumAir")) return MeshSupport.EMPTY;
        if (mixinClassName.contains(".SodiumBridge")) return MeshSupport.ENABLED;
        if (mixinClassName.endsWith(".SodiumChartRadiusMixin")) {
            try {
                var node = MixinService.getService().getBytecodeProvider().getClassNode(targetClassName);
                if (node == null || node.methods.stream().noneMatch(m -> m.name.equals("updateChunks")
                        && m.desc.equals("(Z)V"))) return false;
                for (var method : node.methods) {
                    if (!method.name.equals("createTerrainRenderList") || !method.desc.endsWith(
                            "Lme/jellysquid/mods/sodium/client/render/viewport/Viewport;IZ)V")) continue;
                    for (var instruction : method.instructions) {
                        if (instruction instanceof org.objectweb.asm.tree.MethodInsnNode call
                                && SodiumChartTracker.VISIBLE_CALL.equals("L" + call.owner + ";" + call.name + call.desc)) {
                            return true;
                        }
                    }
                }
            } catch (ClassNotFoundException | IOException unavailable) {
                return false;
            }
            return false;
        }
        boolean frame = mixinClassName.endsWith(".SodiumChartFrameMixin");
        if (frame || mixinClassName.endsWith(".SodiumChartMixin")) {
            try {
                var node = MixinService.getService().getBytecodeProvider().getClassNode(targetClassName);
                if (frame) return node != null && node.fields.stream().anyMatch(f -> f.name.equals("world")
                        && (f.access & Opcodes.ACC_STATIC) == 0
                        && (f.desc.equals("Lnet/minecraft/client/multiplayer/ClientLevel;")
                            || f.desc.equals("Lnet/minecraft/class_638;")))
                        && node.methods.stream().anyMatch(method -> method.name.equals("setupTerrain")
                            && method.desc.endsWith("/viewport/Viewport;IZZ)V"));
                return node != null && supportsChart(node);
            } catch (ClassNotFoundException | IOException unavailable) {
                return false;
            }
        }
        if (mixinClassName.endsWith(".ChartShipRestMixin")) {
            try {
                var ship = MixinService.getService().getBytecodeProvider().getClassNode(targetClassName);
                return ship != null && ship.methods.stream().anyMatch(m -> (m.access & Opcodes.ACC_STATIC) == 0
                        && m.name.equals("holdRestPose") && m.desc.equals("()V"))
                        && ship.fields.stream().anyMatch(f -> (f.access & Opcodes.ACC_STATIC) == 0
                        && f.name.equals("restPosition")
                        && (f.desc.equals("Lnet/minecraft/world/phys/Vec3;") || f.desc.equals("Lnet/minecraft/class_243;")));
            } catch (ClassNotFoundException | IOException unavailable) {
                return false;
            }
        }
        if (mixinClassName.endsWith(".ChartAircraftMixin")) {
            try {
                return hasFlightHistory(MixinService.getService().getBytecodeProvider().getClassNode(targetClassName));
            } catch (ClassNotFoundException | IOException unavailable) {
                return false;
            }
        }
        if (mixinClassName.endsWith(".TrainCourseMixin")) return FlywheelVersion.supportsTrains()
                && Boolean.getBoolean("ringworld.createCompatTrainGameplay");
        if (mixinClassName.contains(".mixin.compat.Flywheel")) return FlywheelVersion.supported();
        var loader = getClass().getClassLoader();
        boolean sodium = loader.getResource("me/jellysquid/mods/sodium/client/render/SodiumWorldRenderer.class") != null;
        if (mixinClassName.endsWith(".ChunkRenderingDataPreparerMixin")
                || mixinClassName.endsWith(".VanillaSectionCoverageMixin")
                || mixinClassName.endsWith(".LegacyTerrainHandoffBlendMixin")) return !sodium;
        if (mixinClassName.endsWith(".SodiumSectionCoverageMixin")) return sodium;
        if (mixinClassName.endsWith(".IndigoDripstoneOffsetMixin")) {
            return loader.getResource(targetClassName.replace('.', '/') + ".class") != null;
        }
        if (!mixinClassName.contains(".mixin.compat.")) return true;
        return sodium && loader.getResource(targetClassName.replace('.', '/') + ".class") != null;
    }
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) { }
    public List<String> getMixins() { return null; }
    public void preApply(String name, ClassNode node, String mixin, IMixinInfo info) { }
    public void postApply(String name, ClassNode node, String mixin, IMixinInfo info) { }

    private static final class MeshSupport {
        static final boolean ENABLED = SodiumMeshLayout.supports(RingOptionalRenderMixins.class.getClassLoader());
        static final boolean EMPTY = ENABLED && SodiumMeshLayout.airGraph(RingOptionalRenderMixins.class.getClassLoader());
    }

    static boolean supportsChart(ClassNode node) {
        if (node.fields.stream().noneMatch(f -> f.name.equals("chunkStatus") && (f.access & Opcodes.ACC_STATIC) == 0
                && f.desc.equals("Lit/unimi/dsi/fastutil/longs/Long2IntOpenHashMap;"))) return false;
        for (String name : List.of("onChunkStatusAdded", "onChunkStatusRemoved")) {
            if (node.methods.stream().noneMatch(m -> m.name.equals(name) && m.desc.equals("(III)V")
                    && (m.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PUBLIC)) == Opcodes.ACC_PUBLIC)) return false;
        }
        return true;
    }
}
