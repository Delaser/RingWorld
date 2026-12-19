package dev.ringworld.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ringworld.server.RingNether;
import dev.ringworld.world.RingStructureWindow;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Keep fortress and other structure checks aligned with the blocks placed across either seam. */
@Mixin(StructureManager.class)
abstract class TorusStructureQueryMixin {
    @Shadow @Final private LevelAccessor level;

    @WrapOperation(method = {
            "getStructureAt(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/levelgen/structure/Structure;)Lnet/minecraft/world/level/levelgen/structure/StructureStart;",
            "getStructureAt(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/HolderSet;)Lnet/minecraft/world/level/levelgen/structure/StructureStart;"
    }, require = 2, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/BoundingBox;isInside(Lnet/minecraft/core/Vec3i;)Z"))
    private boolean ringworld$locateStructure(BoundingBox box, Vec3i pos, Operation<Boolean> original) {
        return original.call(box, pos) || ringworld$insideWrapped(box, pos.getX(), pos.getY(), pos.getZ());
    }

    // From 26.3 the BlockPos overload delegates to this integer-coordinate test.
    @WrapOperation(method = "structureHasPieceAt(IIILnet/minecraft/world/level/levelgen/structure/StructureStart;)Z",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/levelgen/structure/BoundingBox;isInside(III)Z"))
    private boolean ringworld$locatePieceAt(BoundingBox box, int x, int y, int z, Operation<Boolean> original) {
        return original.call(box, x, y, z) || ringworld$insideWrapped(box, x, y, z);
    }

    @Unique
    private boolean ringworld$insideWrapped(BoundingBox box, int x, int y, int z) {
        if (y < box.minY() || y > box.maxY()) return false;
        if (!(level instanceof WorldGenLevel region) || region.getLevel().dimension() != Level.NETHER) return false;
        var ring = RingNether.geometry(region.getLevel().getServer());
        return ring != null && RingStructureWindow.needsImage(box, x, z, x, z, ring)
                && box.isInside(RingStructureWindow.near(box, x, y, z, ring));
    }
}
