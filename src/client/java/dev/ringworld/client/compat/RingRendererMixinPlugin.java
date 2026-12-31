package dev.ringworld.client.compat;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

/** Select client integrations by the bytecode they use, without initializing optional classes. */
public final class RingRendererMixinPlugin implements IMixinConfigPlugin {
    private Boolean supportsBridge;
    private Boolean supportsAir;

    @Override
    public boolean shouldApplyMixin(String target, String mixin) {
        if (mixin.contains(".SodiumAir")) {
            if (supportsBridge == null) supportsBridge = SodiumMeshLayout.supports(getClass().getClassLoader());
            if (supportsAir == null) supportsAir = supportsBridge && SodiumMeshLayout.airGraph(getClass().getClassLoader());
            return supportsAir;
        }
        if (mixin.contains(".SodiumBridge")) {
            if (supportsBridge == null) supportsBridge = SodiumMeshLayout.supports(getClass().getClassLoader());
            return supportsBridge;
        }
        boolean frame = mixin.endsWith(".SodiumChartFrameMixin");
        if (frame || mixin.endsWith(".SodiumChartMixin")) {
            try {
                var node = MixinService.getService().getBytecodeProvider().getClassNode(target);
                if (frame) return node != null && node.fields.stream().anyMatch(f -> f.name.equals("level")
                        && (f.access & Opcodes.ACC_STATIC) == 0
                        && (f.desc.equals("Lnet/minecraft/client/multiplayer/ClientLevel;")
                            || f.desc.equals("Lnet/minecraft/class_638;")))
                        && node.methods.stream().anyMatch(method -> method.name.equals("setupTerrain")
                            && method.desc.endsWith("/viewport/Viewport;ZZ)V"));
                return node != null && supportsChart(node);
            } catch (ClassNotFoundException | IOException unavailable) {
                return false;
            }
        }
        boolean aircraft = mixin.equals("dev.ringworld.client.mixin.chart.ChartAircraftMixin");
        if (aircraft || mixin.equals("dev.ringworld.client.mixin.chart.ChartRestPoseMixin")) {
            try {
                var node = MixinService.getService().getBytecodeProvider().getClassNode(target);
                return aircraft ? hasFlightHistory(node) : hasRestPose(node);
            } catch (ClassNotFoundException | IOException unavailable) {
                return false;
            }
        }
        if (!mixin.equals("dev.ringworld.client.mixin.LegacyTerrainHandoffBlendMixin")
                && !mixin.equals("dev.ringworld.client.mixin.DetachedCameraVisibilityMixin")) return true;
        try {
            return MixinService.getService().getBytecodeProvider()
                    .getClassNode("net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer") == null;
        } catch (ClassNotFoundException absent) {
            return true;
        } catch (IOException error) {
            throw new IllegalStateException("Could not inspect the Sodium renderer", error);
        }
    }

    /** Check the private pose reader in both named and Fabric intermediary namespaces. */
    static boolean hasRestPose(ClassNode type) {
        if (type == null) return false;
        return type.fields.stream().anyMatch(field -> field.name.equals("restPosition")
                && (field.access & Opcodes.ACC_STATIC) == 0
                && (field.desc.equals("Lnet/minecraft/world/phys/Vec3;")
                    || field.desc.equals("Lnet/minecraft/class_243;")))
                && type.methods.stream().anyMatch(method -> method.name.equals("holdRestPose")
                && method.desc.equals("()V") && (method.access & Opcodes.ACC_STATIC) == 0);
    }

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

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> mine, Set<String> other) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}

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
