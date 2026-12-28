package dev.ringworld.world;

import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Keep invokespecial to an interface outside Forge 47's class mixin rewriter. */
public interface NativeEntityQueries extends LevelAccessor {
    default List<VoxelShape> ringworld$nativeCollisions(Entity source, AABB query) {
        return LevelAccessor.super.getEntityCollisions(source, query);
    }

    default boolean ringworld$nativePlacement(Entity source, VoxelShape query) {
        return LevelAccessor.super.isUnobstructed(source, query);
    }
}
