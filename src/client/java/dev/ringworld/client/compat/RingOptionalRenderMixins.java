package dev.ringworld.client.compat;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Optional renderer adapters do not load foreign classes during discovery. */
public final class RingOptionalRenderMixins implements IMixinConfigPlugin {
    private Boolean supportsBridge, supportsAir;

    public void onLoad(String mixinPackage) { }
    public String getRefMapperConfig() { return null; }
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (!mixinClassName.contains(".compat.")) return true;
        var loader = getClass().getClassLoader();
        String target = targetClassName.replace('.', '/') + ".class";
        if (loader.getResource("net/caffeinemc/mods/sodium/client/SodiumClientMod.class") == null
                || loader.getResource(target) == null) return false;
        if (mixinClassName.contains(".SodiumAir")) {
            if (supportsBridge == null) supportsBridge = SodiumMeshLayout.supports(loader);
            if (supportsAir == null) supportsAir = supportsBridge && SodiumMeshLayout.airGraph(loader);
            return supportsAir;
        }
        if (mixinClassName.contains(".SodiumBridge")) {
            if (supportsBridge == null) supportsBridge = SodiumMeshLayout.supports(loader);
            return supportsBridge;
        }
        if (mixinClassName.contains(".Iris") && !IrisProgramLayout.accepts(loader, mixinClassName)) return false;
        boolean frame = mixinClassName.endsWith(".SodiumChartFrameMixin");
        boolean cull = mixinClassName.endsWith(".SodiumChartCullMixin");
        if (!frame && !cull && !mixinClassName.endsWith(".SodiumChartMixin")) return true;
        try (var bytes = loader.getResourceAsStream(target)) {
            if (bytes == null) return false;
            var node = new ClassNode();
            new ClassReader(bytes).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);
            if (cull) return supportsChartCull(node);
            if (frame) return node.fields.stream().anyMatch(f -> f.name.equals("level")
                    && (f.access & Opcodes.ACC_STATIC) == 0
                    && f.desc.equals("Lnet/minecraft/client/multiplayer/ClientLevel;"));
            return supportsChart(node);
        } catch (IOException | IllegalArgumentException unsupported) {
            return false;
        }
    }

    static boolean supportsChartCull(ClassNode node) {
        // The older renderer supplies Camera before Viewport. Only bind by name
        // when there is exactly one instance method with a known signature.
        var trees = node.methods.stream().filter(m -> m.name.equals("prepareRenderTrees")).toList();
        if (trees.size() != 1 || (trees.getFirst().access & Opcodes.ACC_STATIC) != 0) return false;
        String params = "Lnet/caffeinemc/mods/sodium/client/render/viewport/Viewport;"
                + "Lnet/caffeinemc/mods/sodium/client/util/FogParameters;Z)V";
        String desc = trees.getFirst().desc;
        if (!desc.equals("(" + params) && !desc.equals("(Lnet/minecraft/client/Camera;" + params)) return false;
        return node.fields.stream().anyMatch(f -> f.name.equals("level")
                && (f.access & (Opcodes.ACC_STATIC | Opcodes.ACC_FINAL)) == Opcodes.ACC_FINAL
                && f.desc.equals("Lnet/minecraft/client/multiplayer/ClientLevel;"))
                && node.methods.stream().anyMatch(m -> m.name.equals("consumeCullTaskResults")
                && (m.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) == Opcodes.ACC_PRIVATE
                && m.desc.equals("(Z)V"));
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
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) { }
    public List<String> getMixins() { return null; }
    public void preApply(String name, ClassNode node, String mixin, IMixinInfo info) { }
    public void postApply(String name, ClassNode node, String mixin, IMixinInfo info) { }
}
