package dev.ringworld.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ringworld.world.RingTemplateCache;
import java.util.Map;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ForkJoinTask;
import java.util.function.Function;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The template repository is shared by the server, before dimension-specific
 * placement. Only change the fork-join worker path that can re-enter get(). */
@Mixin(StructureTemplateManager.class)
abstract class StructureTemplateCacheMixin {
    @WrapOperation(method = "get", at = @At(value = "INVOKE", remap = false,
            target = "Ljava/util/Map;computeIfAbsent(Ljava/lang/Object;Ljava/util/function/Function;)Ljava/lang/Object;"))
    private Object ringworld$loadOutsideReservation(Map<Object, Object> map, Object id,
            Function<Object, Object> load, Operation<Object> original) {
        if (ForkJoinTask.inForkJoinPool() && map instanceof ConcurrentMap<Object, Object> concurrent) {
            return RingTemplateCache.get(concurrent, id, load);
        }
        return original.call(map, id, load);
    }
}
