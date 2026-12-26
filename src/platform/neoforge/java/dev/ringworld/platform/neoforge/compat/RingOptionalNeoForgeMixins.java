package dev.ringworld.platform.neoforge.compat;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Select optional adapters by the methods present in the running installation. */
public final class RingOptionalNeoForgeMixins implements IMixinConfigPlugin {
    @Override public void onLoad(String name) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String target, String mixin) {
        if (mixin.endsWith(".RailCameraMoveMixin"))
            return supports(target, node -> RingCameraBinding.accepts(node, false));
        if (mixin.endsWith(".RailCameraCorrectionMixin"))
            return supports(target, node -> RingCameraBinding.accepts(node, true));
        if (mixin.endsWith(".SmallShipsConfigMixin"))
            return supports(target, RingConfigBinding::unconditionalFileReader);
        return true;
    }
    @Override public void acceptTargets(Set<String> own, Set<String> other) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}

    private static boolean supports(String name, Predicate<ClassNode> check) {
        try (var data = RingOptionalNeoForgeMixins.class.getClassLoader().getResourceAsStream(
                name.replace('.', '/') + ".class")) {
            if (data == null) return false;
            var node = new ClassNode();
            new ClassReader(data).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return check.test(node);
        } catch (IOException | IllegalArgumentException unsupported) {
            return false;
        }
    }
}
