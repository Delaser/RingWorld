package dev.ringworld.client.compat;

import java.util.List;
import java.util.Set;
import dev.ringworld.platform.FlywheelVersion;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Optional renderer adapters do not load foreign classes during discovery. */
public final class RingOptionalRenderMixins implements IMixinConfigPlugin {
    public void onLoad(String mixinPackage) { }
    public String getRefMapperConfig() { return null; }
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith(".CreateTrainRenderMixin")) return FlywheelVersion.supportsTrains();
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
    public void preApply(String name, ClassNode node, String mixin, IMixinInfo info) {
        if (mixin.endsWith(".CreateTrainRenderMixin")) TrainRenderBindings.apply(node);
    }
    public void postApply(String name, ClassNode node, String mixin, IMixinInfo info) { }
}
