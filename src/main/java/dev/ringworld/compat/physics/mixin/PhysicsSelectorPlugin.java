package dev.ringworld.compat.physics.mixin;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.objectweb.asm.Type;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.injection.selectors.ElementNode;
import org.spongepowered.asm.mixin.injection.selectors.ISelectorContext;
import org.spongepowered.asm.mixin.injection.selectors.ITargetSelector;
import org.spongepowered.asm.mixin.injection.selectors.ITargetSelectorDynamic;
import org.spongepowered.asm.mixin.injection.selectors.MatchResult;
import org.spongepowered.asm.mixin.injection.selectors.TargetSelector;

/**
 * Mixin excludes already merged callbacks from plural selectors, including
 * regexes. Select one named callback without depending on its generated id.
 * The injectors separately match the exact physics math descriptors.
 */
public final class PhysicsSelectorPlugin implements IMixinConfigPlugin {
    @ITargetSelectorDynamic.SelectorId(namespace = "ringworld", value = "attachment")
    public record Attachment(String suffix) implements ITargetSelectorDynamic {
        public static Attachment parse(String input, ISelectorContext context) {
            if (!input.equals("tick") && !input.equals("pre") && !input.equals("canInteractWithBlock")
                    && !input.equals("fixRidingBoundingBox")) {
                throw new IllegalArgumentException(input);
            }
            return new Attachment("$sable$" + input);
        }

        @Override public ITargetSelector next() { return null; }
        @Override public ITargetSelector configure(Configure mode, String... args) { return this; }
        @Override public ITargetSelector validate() { return this; }
        @Override public ITargetSelector attach(ISelectorContext context) { return this; }
        @Override public int getMinMatchCount() { return 0; }
        @Override public int getMaxMatchCount() { return 1; }

        @Override public <T> MatchResult match(ElementNode<T> node) {
            String name = node.getName();
            if (suffix.equals("$sable$fixRidingBoundingBox")) {
                String box = Type.getDescriptor(AABB.class);
                return name != null && name.startsWith("redirect$") && name.endsWith(suffix)
                        && node.getDesc().equals("(" + box + box + ")" + box)
                        ? MatchResult.EXACT_MATCH : MatchResult.NONE;
            }
            if (name == null || !name.startsWith("handler$") || !name.endsWith(suffix)) {
                return MatchResult.NONE;
            }
            String descriptor = node.getDesc();
            boolean signature = suffix.equals("$sable$canInteractWithBlock")
                    ? descriptor.equals("(" + Type.getDescriptor(BlockPos.class)
                            + "DLorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V")
                    : descriptor.startsWith("(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;");
            return signature ? MatchResult.EXACT_MATCH : MatchResult.NONE;
        }
    }

    @Override public void onLoad(String pkg) { TargetSelector.register(Attachment.class, "ringworld"); }
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String target, String mixin) {
        return getClass().getClassLoader().getResource(
                "dev/ryanhcode/sable/api/sublevel/SubLevelContainer.class") != null;
    }
    @Override public void acceptTargets(Set<String> own, Set<String> other) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
