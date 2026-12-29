package dev.ringworld.compat.create608;

import dev.ringworld.platform.FlywheelVersion;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** No Create types are resolved on unqualified installations. */
public final class TrainMixinPlugin implements IMixinConfigPlugin {
    public void onLoad(String name) { }
    public String getRefMapperConfig() { return null; }
    public boolean shouldApplyMixin(String target, String mixin) {
        if (!FlywheelVersion.supportsTrains()) return false;
        if (mixin.endsWith(".RailCameraMoveMixin")) return RingCameraBinding.supports(target, false);
        if (mixin.endsWith(".RailCameraCorrectionMixin") || mixin.endsWith(".RailCameraGrantMixin"))
            return RingCameraBinding.supports(target, true);
        return true;
    }
    public void acceptTargets(Set<String> mine, Set<String> others) { }
    public List<String> getMixins() { return null; }
    public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) { }
    public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) { }
}
