package dev.ringworld.mixin;

import dev.ringworld.server.RingNether;
import dev.ringworld.world.RingStructureWindow;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ChunkGenerator.class)
abstract class TorusStructureReferencesMixin {
    @Redirect(method = "createReferences", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/ChunkPos;asLong(II)J"))
    private long ringworld$canonicalReference(int x, int z, WorldGenLevel region,
            net.minecraft.world.level.StructureManager structures, net.minecraft.world.level.chunk.ChunkAccess target) {
        var world = region.getLevel();
        var ring = world.dimension() == Level.NETHER ? RingNether.geometry(world.getServer()) : null;
        return ring == null ? ChunkPos.asLong(x, z)
                : ChunkPos.asLong(Math.floorMod(x, ring.circumferenceChunks()), ring.wrapChunkZ(z));
    }

    @Redirect(method = "createReferences", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/BoundingBox;intersects(IIII)Z"))
    private boolean ringworld$intersects(BoundingBox box, int x, int z, int maxX, int maxZ, WorldGenLevel region,
            net.minecraft.world.level.StructureManager structures, net.minecraft.world.level.chunk.ChunkAccess target) {
        if (box.intersects(x, z, maxX, maxZ)) return true;
        var world = region.getLevel();
        var ring = world.dimension() == Level.NETHER ? RingNether.geometry(world.getServer()) : null;
        if (ring == null) return false;
        var first = RingStructureWindow.near(box, x, 0, z, ring);
        return box.intersects(first.getX(), first.getZ(), first.getX() + (maxX - x), first.getZ() + (maxZ - z));
    }
}
