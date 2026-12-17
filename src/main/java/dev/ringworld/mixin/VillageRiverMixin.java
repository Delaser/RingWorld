package dev.ringworld.mixin;

import dev.ringworld.world.RingWorldGeneratorAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.apache.commons.lang3.mutable.MutableObject;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Let the village planner try another child before it reserves a site in the channel. */
@Mixin(targets = "net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement$Placer")
abstract class VillageRiverMixin {
    @Shadow @Final private ChunkGenerator chunkGenerator;

    // Each placement owns its own Placer. Refresh the flag before trying each connector's children.
    @Unique private boolean ringworld$villagePool;

    @ModifyArg(method = "tryPlacingChildren", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/Registry;getHolder(Lnet/minecraft/resources/ResourceKey;)Ljava/util/Optional;"), index = 0)
    private ResourceKey<StructureTemplatePool> ringworld$rememberPool(ResourceKey<StructureTemplatePool> pool) {
        var id = pool.location();
        ringworld$villagePool = id.getNamespace().equals("minecraft") && id.getPath().startsWith("village/");
        return pool;
    }

    @Redirect(method = "tryPlacingChildren", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/shapes/Shapes;joinIsNotEmpty(Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/BooleanOp;)Z"))
    private boolean ringworld$reserveRiver(VoxelShape free, VoxelShape candidate, BooleanOp op,
            PoolElementStructurePiece parent, MutableObject<VoxelShape> placement, int depth, boolean expand,
            LevelHeightAccessor height, RandomState state) {
        boolean occupied = Shapes.joinIsNotEmpty(free, candidate, op);
        if (occupied || !ringworld$villagePool || op != BooleanOp.ONLY_SECOND || candidate.isEmpty()
                || !(chunkGenerator instanceof RingWorldGeneratorAccess access)
                || access.ringworld$getGeometry() == null
                || !access.ringworld$getGenerationSettings().valleyRiver()) return occupied;
        // The second shape is the final inclusive box inset by 0.25 on every face.
        var box = candidate.bounds();
        int sea = chunkGenerator.getSeaLevel();
        if (box.maxY <= sea - 2 || box.minY >= sea + 4) return false;
        return access.ringworld$riverField(state).intersectsBoatLane(
                (int)Math.floor(box.minX), (int)Math.ceil(box.maxX) - 1,
                (int)Math.floor(box.minZ), (int)Math.ceil(box.maxZ) - 1);
    }
}
