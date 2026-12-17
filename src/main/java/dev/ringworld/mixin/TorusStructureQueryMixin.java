package dev.ringworld.mixin;

import dev.ringworld.server.RingNether;
import dev.ringworld.world.RingStructureWindow;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(StructureManager.class)
abstract class TorusStructureQueryMixin {
    @Shadow @Final private LevelAccessor level;

    @Redirect(method = {"getStructureAt", "structureHasPieceAt"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/BoundingBox;isInside(Lnet/minecraft/core/Vec3i;)Z"))
    private boolean ringworld$locatePiece(BoundingBox box, Vec3i pos) {
        if (box.isInside(pos)) return true;
        if (!(level instanceof WorldGenLevel region) || region.getLevel().dimension() != Level.NETHER) return false;
        var ring = RingNether.geometry(region.getLevel().getServer());
        return ring != null && box.isInside(RingStructureWindow.near(box, pos.getX(), pos.getY(), pos.getZ(), ring));
    }
}
