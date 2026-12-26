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
    @Override
    public boolean shouldApplyMixin(String target, String mixin) {
        if (mixin.equals("dev.ringworld.client.mixin.chart.ChartAircraftMixin")) {
            try {
                return hasFlightHistory(MixinService.getService().getBytecodeProvider().getClassNode(target));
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
}
