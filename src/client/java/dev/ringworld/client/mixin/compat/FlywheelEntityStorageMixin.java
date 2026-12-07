package dev.ringworld.client.mixin.compat;

import dev.engine_room.flywheel.api.visual.EntityVisual;
import dev.engine_room.flywheel.api.visualization.EntityVisualizer;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.ringworld.client.compat.FlywheelEntityEmbeddings;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "dev.engine_room.flywheel.impl.visualization.storage.EntityStorage", remap = false)
abstract class FlywheelEntityStorageMixin {
    @Redirect(method = "createRaw", at = @At(value = "INVOKE",
            target = "Ldev/engine_room/flywheel/api/visualization/EntityVisualizer;createVisual"))
    private EntityVisual<?> ringworld$createOwnedVisual(EntityVisualizer<Entity> visualizer,
            VisualizationContext context, Entity entity, float partialTick) {
        return FlywheelEntityEmbeddings.create(visualizer, context, entity, partialTick);
    }
}
