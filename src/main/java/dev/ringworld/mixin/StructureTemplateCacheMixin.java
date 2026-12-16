package dev.ringworld.mixin;

import dev.ringworld.world.RingTemplateCache;
import java.util.Map;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ForkJoinTask;
import java.util.function.Function;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The template repository is shared by the server, before dimension-specific
 * placement. Only change the fork-join worker path that can re-enter get(). */
@Mixin(value = StructureTemplateManager.class, priority = 900)
abstract class StructureTemplateCacheMixin {
    // Forge 47 has no bundled MixinExtras. Let an existing redirect own a
    // replaced cache call rather than assuming it still uses vanilla storage.
    @Redirect(require = 0, method = "get", at = @At(value = "INVOKE", remap = false,
            target = "Ljava/util/Map;computeIfAbsent(Ljava/lang/Object;Ljava/util/function/Function;)Ljava/lang/Object;"))
    private Object ringworld$loadOutsideReservation(Map<Object, Object> map, Object id,
            Function<Object, Object> load) {
        if (ForkJoinTask.inForkJoinPool() && map instanceof ConcurrentMap<Object, Object> concurrent) {
            return RingTemplateCache.get(concurrent, id, load);
        }
        return map.computeIfAbsent(id, load);
    }
}
