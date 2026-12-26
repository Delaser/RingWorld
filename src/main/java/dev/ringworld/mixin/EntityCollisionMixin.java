package dev.ringworld.mixin;

import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.ExternalChunkSpace;
import dev.ringworld.world.RingTopology;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import dev.ringworld.world.NativeEntityQueries;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;

/** Forge 47 cannot inject into EntityGetter. Keep its default predicates and shape tests intact. */
@Mixin(Level.class)
abstract class EntityCollisionMixin implements NativeEntityQueries {
    @Override
    public List<VoxelShape> getEntityCollisions(Entity source, AABB query) {
        var shapes = ringworld$nativeCollisions(source, query);
        if (shapes.isEmpty() || !((Object) this instanceof ServerLevel world)
                || !RingWorldServer.periodic(world)) return shapes;
        var center = query.getCenter();
        List<VoxelShape> moved = null;
        for (int i = 0; i < shapes.size(); i++) {
            var shape = shapes.get(i);
            if (shape.isEmpty()) continue;
            var bounds = shape.bounds();
            var local = RingWorldServer.localHitbox(world, bounds, center);
            if (local == bounds) continue;
            if (moved == null) moved = new ArrayList<>(shapes);
            // The provider may also rotate and elevate a storage-space box.
            if (ExternalChunkSpace.owns(world, RingWorldServer.geometryFor(world), BlockPos.containing(bounds.getCenter())))
                moved.set(i, net.minecraft.world.phys.shapes.Shapes.create(local));
            else moved.set(i, shape.move(local.minX - bounds.minX, 0, local.minZ - bounds.minZ));
        }
        return moved == null ? shapes : List.copyOf(moved);
    }

    @Override
    public boolean isUnobstructed(Entity source, VoxelShape query) {
        if (!ringworld$nativePlacement(source, query)) return false;
        if (query.isEmpty() || !((Object) this instanceof ServerLevel world)
                || !RingWorldServer.periodic(world)) return true;
        var ring = RingWorldServer.geometryFor(world);
        var bounds = query.bounds();
        if (!RingTopology.needsEntityImages(bounds, ring)
                || ExternalChunkSpace.owns(world, ring, BlockPos.containing(bounds.getCenter()))) return true;
        for (var image : new RingTopology(ring).entityQueryBoxes(bounds)) {
            double dx = image.minX - bounds.minX, dz = image.minZ - bounds.minZ;
            if ((dx != 0 || dz != 0) && !ringworld$nativePlacement(source, query.move(dx, 0, dz)))
                return false;
        }
        return true;
    }
}

