package dev.ringworld.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.server.RingNether;
import dev.ringworld.world.RingStructureWindow;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ChunkGenerator.class)
abstract class TorusStructureReferencesMixin {
    @ModifyExpressionValue(method = "createReferences", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/ChunkPos;pack(II)J"))
    private long ringworld$canonicalReference(long packed, @Local(argsOnly = true) WorldGenLevel region) {
        var world = region.getLevel();
        var ring = world.dimension() == Level.NETHER ? RingNether.geometry(world.getServer()) : null;
        return ring == null ? packed : ChunkPos.pack(Math.floorMod(ChunkPos.getX(packed), ring.circumferenceChunks()),
                ring.wrapChunkZ(ChunkPos.getZ(packed)));
    }

    @WrapOperation(method = "createReferences", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/BoundingBox;intersects(IIII)Z"))
    private boolean ringworld$intersects(BoundingBox box, int x, int z, int maxX, int maxZ,
            Operation<Boolean> original, @Local(argsOnly = true) WorldGenLevel region) {
        if (original.call(box, x, z, maxX, maxZ)) return true;
        var world = region.getLevel();
        var ring = world.dimension() == Level.NETHER ? RingNether.geometry(world.getServer()) : null;
        if (ring == null || !RingStructureWindow.needsImage(box, x, z, maxX, maxZ, ring)) return false;
        var first = RingStructureWindow.near(box, x, 0, z, ring);
        return original.call(box, first.getX(), first.getZ(), first.getX() + (maxX - x), first.getZ() + (maxZ - z));
    }
}
