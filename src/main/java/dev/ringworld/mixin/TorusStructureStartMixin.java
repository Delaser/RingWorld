package dev.ringworld.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.server.RingNether;
import dev.ringworld.world.RingStructureWindow;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(StructureStart.class)
abstract class TorusStructureStartMixin {
    @Shadow public abstract BoundingBox getBoundingBox();

    @ModifyVariable(method = "placeInChunk", at = @At("HEAD"), argsOnly = true)
    private BoundingBox ringworld$placementWindow(BoundingBox target, @Local(argsOnly = true) WorldGenLevel region) {
        var world = region.getLevel();
        var ring = world.dimension() == Level.NETHER ? RingNether.geometry(world.getServer()) : null;
        return ring == null ? target : RingStructureWindow.window(getBoundingBox(), target, ring);
    }

    @ModifyVariable(method = "placeInChunk", at = @At("HEAD"), argsOnly = true)
    private ChunkPos ringworld$placementChunk(ChunkPos target, @Local(argsOnly = true) WorldGenLevel region) {
        var world = region.getLevel();
        var ring = world.dimension() == Level.NETHER ? RingNether.geometry(world.getServer()) : null;
        return ring == null ? target : RingStructureWindow.chunk(getBoundingBox(), target, ring);
    }
}
