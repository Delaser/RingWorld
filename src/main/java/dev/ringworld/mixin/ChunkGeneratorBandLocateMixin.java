package dev.ringworld.mixin;

import com.mojang.datafixers.util.Pair;
import dev.ringworld.server.RingWorldServer;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Discard exterior map targets before vanilla loads the candidate or consumes its reference. */
@Mixin(ChunkGenerator.class)
abstract class ChunkGeneratorBandLocateMixin {
    @Inject(method = "getStructureGeneratingAt", at = @At("HEAD"), cancellable = true)
    private static void ringworld$skipExteriorCandidate(Set<Holder<Structure>> structures, LevelReader level,
            StructureManager manager, boolean skipKnown, StructurePlacement placement, ChunkPos chunk,
            CallbackInfoReturnable<Pair<BlockPos, Holder<Structure>>> cir) {
        if (level instanceof ServerLevel world && world.dimension() == Level.OVERWORLD
                && placement instanceof RandomSpreadStructurePlacement
                && !RingWorldServer.canLocateStructureAt(world, placement.getLocatePos(chunk).getZ())) {
            cir.setReturnValue(null);
        }
    }
}
