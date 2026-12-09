package dev.ringworld.server;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Discover optional C2ME targets without loading or initializing their classes. */
public final class RingOptionalChunkMixins implements IMixinConfigPlugin {
    public void onLoad(String mixinPackage) { }
    public String getRefMapperConfig() { return null; }
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (!mixinClassName.contains(".mixin.c2me.")) return true;
        if (mixinClassName.endsWith(".SeededNoiseRouterMixin")) {
            return present("com.ishland.c2me.opts.dfc.common.gen.CompiledDensityFunction")
                    || present("com.ishland.c2me.opts.dfc.common.gen.jvm.CompiledDensityFunction");
        }
        if (mixinClassName.endsWith(".CompiledDensity")) return present(targetClassName);
        return present("com.ishland.c2me.rewrites.chunksystem.common.TheChunkSystem")
                && present(targetClassName);
    }

    private boolean present(String name) {
        return getClass().getClassLoader().getResource(name.replace('.', '/') + ".class") != null;
    }
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) { }
    public List<String> getMixins() { return null; }
    public void preApply(String name, ClassNode node, String mixin, IMixinInfo info) { }
    public void postApply(String name, ClassNode node, String mixin, IMixinInfo info) { }
}
