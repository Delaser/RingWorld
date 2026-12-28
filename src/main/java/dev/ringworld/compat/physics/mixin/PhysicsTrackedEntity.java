package dev.ringworld.compat.physics.mixin;

import net.minecraft.server.level.ServerEntity;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The native field stays in the normal loader mapping pass. */
@Mixin(ServerEntity.class)
public interface PhysicsTrackedEntity {
    @Accessor("entity")
    Entity ringworld$trackedEntity();
}
