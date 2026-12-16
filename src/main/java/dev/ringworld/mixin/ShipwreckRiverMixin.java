package dev.ringworld.mixin;

import dev.ringworld.world.RingWorldGeneratorAccess;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.structures.ShipwreckStructure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Move the whole wreck before start bounds, references or blocks are written. */
@Mixin(ShipwreckStructure.class)
abstract class ShipwreckRiverMixin {
    @Inject(method = "generatePieces", at = @At("RETURN"))
    private void ringworld$clearBoatLane(StructurePiecesBuilder builder,
                                         Structure.GenerationContext context, CallbackInfo ci) {
        if (!(context.chunkGenerator() instanceof RingWorldGeneratorAccess access)
                || access.ringworld$getGeometry() == null
                || !access.ringworld$getGenerationSettings().valleyRiver() || builder.isEmpty()) return;
        var box = builder.getBoundingBox();
        var field = access.ringworld$riverField(context.randomState());
        int shift = field.wreckShift(box.minX(), box.maxX(), box.minZ(), box.maxZ(),
                access.ringworld$getWallStyle().thicknessBlocks());
        if (shift != 0) builder.build().pieces().forEach(piece -> piece.move(0, 0, shift));
    }
}
