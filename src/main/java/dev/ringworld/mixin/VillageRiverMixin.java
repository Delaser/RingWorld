package dev.ringworld.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.world.RingWorldGeneratorAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Let the village planner try another child before it reserves a site in the channel. */
@Mixin(targets = "net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement$Placer")
abstract class VillageRiverMixin {
    @Shadow @Final private ChunkGenerator chunkGenerator;

    // The four boxes here are the parent, expansion, raw candidate and final candidate.
    @ModifyExpressionValue(method = "tryPlacingChildren", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/shapes/Shapes;joinIsNotEmpty(Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/BooleanOp;)Z"))
    private boolean ringworld$reserveRiver(boolean occupied, @Local(argsOnly = true) RandomState state,
            @Local ResourceKey<StructureTemplatePool> pool, @Local(ordinal = 3) BoundingBox box) {
        if (occupied || !(chunkGenerator instanceof RingWorldGeneratorAccess access)
                || access.ringworld$getGeometry() == null
                || !access.ringworld$getGenerationSettings().valleyRiver()) return occupied;
        var id = pool.identifier();
        if (!id.getNamespace().equals("minecraft") || !id.getPath().startsWith("village/")) return false;
        int sea = chunkGenerator.getSeaLevel();
        if (box.maxY() < sea - 2 || box.minY() > sea + 3) return false;
        var field = access.ringworld$riverField(state);
        return field.intersectsBoatLane(box.minX(), box.maxX(), box.minZ(), box.maxZ());
    }
}
