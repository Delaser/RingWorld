package dev.ringworld.mixin;

import dev.ringworld.server.RingNether;
import dev.ringworld.world.RingStructureWindow;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Map;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Preserve canonical cross-seam starts through vanilla's flat distance check. */
@Mixin(ChunkSerializer.class)
abstract class TorusReferenceLoadMixin {
    @Shadow
    private static Map<Structure, LongSet> unpackStructureReferences(
            RegistryAccess registry, ChunkPos pos, CompoundTag structures) {
        throw new AssertionError();
    }

    @Redirect(method = "read", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/storage/ChunkSerializer;unpackStructureReferences("
                    + "Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/ChunkPos;"
                    + "Lnet/minecraft/nbt/CompoundTag;)Ljava/util/Map;"))
    private static Map<Structure, LongSet> ringworld$readReferences(
            RegistryAccess registry, ChunkPos owner, CompoundTag structures,
            ServerLevel world, PoiManager poi, RegionStorageInfo storage, ChunkPos chunk, CompoundTag source) {
        var ring = world.dimension() == Level.NETHER ? RingNether.geometry(world.getServer()) : null;
        if (ring == null) return unpackStructureReferences(registry, owner, structures);
        var view = RingStructureWindow.referenceView(structures, owner, ring);
        var result = unpackStructureReferences(registry, owner, view);
        if (view != structures) {
            result.replaceAll((structure, starts) -> RingStructureWindow.canonicalReferences(starts, ring));
        }
        return result;
    }
}
