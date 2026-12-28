package dev.ringworld.server;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Discover optional railway and C2ME targets without loading or initializing their classes. */
public final class RingOptionalChunkMixins implements IMixinConfigPlugin {
    public void onLoad(String mixinPackage) { }
    public String getRefMapperConfig() { return null; }
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.contains(".mixin.rail.")) {
            if (!present(targetClassName)) return false;
            if (mixinClassName.endsWith(".RailCameraMoveMixin")
                    || mixinClassName.endsWith(".RailCameraCorrectionMixin")) {
                return RingCameraBinding.supports(targetClassName, mixinClassName.endsWith("CorrectionMixin"));
            }
            if (mixinClassName.endsWith(".RailCollisionMixin") || mixinClassName.endsWith(".RailNodeMixin")
                    || mixinClassName.endsWith(".RailBogeyMixin")
                    || mixinClassName.endsWith(".RailCarriageMixin") || mixinClassName.endsWith(".RailAlignmentMixin"))
                return supportsRail(targetClassName, mixinClassName);
            return true;
        }
        if (!mixinClassName.contains(".mixin.c2me.")) return true;
        if (mixinClassName.endsWith(".SeededNoiseRouterMixin")) {
            return present("com.ishland.c2me.opts.dfc.common.gen.CompiledDensityFunction")
                    || present("com.ishland.c2me.opts.dfc.common.gen.jvm.CompiledDensityFunction");
        }
        if (mixinClassName.endsWith(".CompiledDensity")) return present(targetClassName);
        return present("com.ishland.c2me.rewrites.chunksystem.common.TheChunkSystem")
                && present(targetClassName);
    }

    // A shadow or a superclass mismatch would otherwise fail before optional injections
    // are considered. Inspect the bytecode without initializing the other mod.
    private boolean supportsRail(String name, String mixin) {
        try (var bytes = getClass().getClassLoader().getResourceAsStream(name.replace('.', '/') + ".class")) {
            if (bytes == null) return false;
            var node = new ClassNode();
            boolean collision = mixin.endsWith(".RailCollisionMixin");
            new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES
                    | (collision ? 0 : ClassReader.SKIP_CODE));
            if (collision) return supportsCollision(node);
            if (mixin.endsWith(".RailBogeyMixin")) return supportsBogey(node);
            if (mixin.endsWith(".RailCarriageMixin")) return supportsCarriage(node);
            if (mixin.endsWith(".RailAlignmentMixin")) {
                String type = node.name.substring(0, node.name.lastIndexOf('/') + 1) + "CarriageContraptionEntity";
                return node.methods.stream().anyMatch(m -> m.name.equals("alignEntity")
                        && m.desc.equals("(L" + type + ";)V") && (m.access & Opcodes.ACC_STATIC) == 0);
            }
            return supportsNode(node);
        } catch (IOException | IllegalArgumentException unsupported) {
            return false;
        }
    }

    // Both endpoints must be available as a pair. An unfamiliar layout keeps
    // its original collision method, independently of the coupling adapter.
    static boolean supportsCollision(ClassNode node) {
        String root = switch (node.name) {
            case "com/zurrtum/create/content/trains/entity/Train" -> "com/zurrtum/create/";
            case "com/simibubi/create/content/trains/entity/Train" -> "com/simibubi/create/";
            default -> null;
        };
        if (root == null) return false;
        String pair = root.equals("com/zurrtum/create/") ? root : "net/createmod/";
        String signature = "(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/phys/Vec3;"
                + "Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/resources/ResourceKey;)L" + pair + "catnip/data/Pair;";
        String contact = root + "content/trains/entity/TravellingPoint";
        String position = "(L" + root + "content/trains/graph/TrackGraph;)Lnet/minecraft/world/phys/Vec3;";
        for (var method : node.methods) {
            if (!method.name.equals("findCollidingTrain") || !method.desc.equals(signature)
                    || (method.access & Opcodes.ACC_STATIC) != 0) continue;
            int count = 0;
            for (var insn : method.instructions) {
                if (insn instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKEVIRTUAL
                        && call.owner.equals(contact) && call.name.equals("getPosition")
                        && call.desc.equals(position)) count++;
            }
            return count == 2;
        }
        return false;
    }

    static boolean supportsBogey(ClassNode node) {
        return node.methods.stream().anyMatch(m -> m.name.equals("getDimension")
                && m.desc.equals("()Lnet/minecraft/resources/ResourceKey;")
                && (m.access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC)) == Opcodes.ACC_PUBLIC);
    }

    static boolean supportsCarriage(ClassNode node) {
        return node.fields.stream().anyMatch(f -> f.name.equals("entities")
                && f.desc.equals("Ljava/util/Map;") && (f.access & (Opcodes.ACC_STATIC | Opcodes.ACC_FINAL)) == Opcodes.ACC_FINAL);
    }

    static boolean supportsNode(ClassNode node) {
        String key = "Lnet/minecraft/resources/ResourceKey;";
        return "net/minecraft/core/Vec3i".equals(node.superName)
                && node.fields.stream().anyMatch(f -> f.name.equals("dimension") && f.desc.equals(key)
                        && (f.access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC)) == Opcodes.ACC_PUBLIC)
                && node.methods.stream().anyMatch(m -> m.name.equals("in")
                        && m.desc.equals("(" + key + ")L" + node.name + ";") && (m.access & Opcodes.ACC_STATIC) == 0)
                && node.methods.stream().anyMatch(m -> m.name.equals("getLocation")
                        && m.desc.equals("()Lnet/minecraft/world/phys/Vec3;") && (m.access & Opcodes.ACC_STATIC) == 0);
    }

    private boolean present(String name) {
        return getClass().getClassLoader().getResource(name.replace('.', '/') + ".class") != null;
    }
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) { }
    public List<String> getMixins() { return null; }
    public void preApply(String name, ClassNode node, String mixin, IMixinInfo info) { }
    public void postApply(String name, ClassNode node, String mixin, IMixinInfo info) { }
}
