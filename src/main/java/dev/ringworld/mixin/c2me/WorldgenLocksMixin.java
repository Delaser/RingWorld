package dev.ringworld.mixin.c2me;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ringworld.server.C2meRingPeriod;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Group;

@Pseudo
@Mixin(targets = "com.ishland.c2me.rewrites.chunksystem.common.statuses.VanillaWorldGenerationDelegate", remap = false)
abstract class WorldgenLocksMixin {
    // C2ME 0.3 takes a center and radius. 0.4 also accepts rectangular lock areas.
    @Group(name = "canonicalLocks", min = 1)
    @ModifyExpressionValue(method = "runTaskWithLockArea", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/ChunkPos;pack(II)J"))
    private static long ringworld$areaLockKey(long key, int x, int z, int width, int depth, @Coerce Object manager) {
        return ringworld$canonicalLock(key, manager);
    }

    @Group(name = "canonicalLocks", min = 1)
    @ModifyExpressionValue(method = "runTaskWithLock", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/ChunkPos;pack(II)J"))
    private static long ringworld$radiusLockKey(long key, ChunkPos center, int radius, @Coerce Object manager) {
        return ringworld$canonicalLock(key, manager);
    }

    private static long ringworld$canonicalLock(long key, Object manager) {
        return ChunkPos.pack(((C2meRingPeriod)manager).ringworld$canonicalX(ChunkPos.getX(key)), ChunkPos.getZ(key));
    }
}
