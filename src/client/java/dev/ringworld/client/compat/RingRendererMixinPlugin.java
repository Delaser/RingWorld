package dev.ringworld.client.compat;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

/** Sodium owns its section visibility and terrain handoff. */
public final class RingRendererMixinPlugin implements IMixinConfigPlugin {
    @Override
    public boolean shouldApplyMixin(String target, String mixin) {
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

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> mine, Set<String> other) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
