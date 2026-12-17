package dev.ringworld.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.world.RingWorldGeneratorAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.RuinedPortalStructure;
import net.minecraft.world.level.levelgen.structure.structures.ShipwreckStructure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Shift the intact template before vanilla stores bounds, references or blocks. */
@Mixin(Structure.class)
abstract class RiverStructureMixin {
    @ModifyExpressionValue(method = "generate", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/pieces/StructurePiecesBuilder;build()Lnet/minecraft/world/level/levelgen/structure/pieces/PiecesContainer;"))
    private PiecesContainer ringworld$clearBoatLane(PiecesContainer pieces,
            @Local(argsOnly = true) ChunkGenerator generator, @Local(argsOnly = true) RandomState state) {
        boolean portal = (Object)this instanceof RuinedPortalStructure;
        if ((!portal && !((Object)this instanceof ShipwreckStructure)) || pieces.pieces().isEmpty()
                || !(generator instanceof RingWorldGeneratorAccess access)
                || access.ringworld$getGeometry() == null
                || !access.ringworld$getGenerationSettings().valleyRiver()) return pieces;
        var box = pieces.calculateBoundingBox();
        // Vanilla adjusts wreck height later. A ruined portal already has its final elevation.
        if (portal && (box.maxY() < generator.getSeaLevel() - 2
                || box.minY() > generator.getSeaLevel() + 3)) return pieces;
        var field = access.ringworld$riverField(state);
        int shift = field.templateShift(box.minX(), box.maxX(), box.minZ(), box.maxZ(),
                access.ringworld$getWallStyle().thicknessBlocks());
        if (shift != 0) pieces.pieces().forEach(piece -> piece.move(0, 0, shift));
        return pieces;
    }
}
