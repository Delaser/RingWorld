package dev.ringworld.mixin;

import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingChunkCoordinates;
import dev.ringworld.world.RingGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the flat generation-region index local while its cached holders have canonical positions. */
@Mixin(WorldGenRegion.class)
abstract class BoundedRegionArrayMixin {
    @Shadow @Final private ServerLevel level;
    @Shadow @Final private ChunkAccess center;
    @Shadow @Final private int size;
    @Shadow @Final @Mutable private ChunkPos firstPos;
    @Shadow @Final @Mutable private ChunkPos lastPos;
    @Unique private RingGeometry ringworld$regionGeometry;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ringworld$setLocalBounds(CallbackInfo ci) {
        if (!RingWorldServer.periodic(level)) return;
        ringworld$regionGeometry = RingWorldServer.geometryFor(level);
        int radius = size / 2;
        int x = center.getPos().x;
        int z = center.getPos().z;
        firstPos = new ChunkPos(x - radius, z - radius);
        lastPos = new ChunkPos(x + radius, z + radius);
    }

    @ModifyVariable(method = {"getChunk(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;", "hasChunk"},
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int ringworld$localChunkX(int x) {
        return ringworld$regionGeometry == null ? x : RingChunkCoordinates.nearestImageChunkX(
                x, center.getPos().x, ringworld$regionGeometry);
    }

    @ModifyVariable(method = {"getChunk(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;", "hasChunk"},
            at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private int ringworld$localChunkZ(int z) {
        return ringworld$regionGeometry == null ? z : ringworld$regionGeometry.nearestChunkZ(z, center.getPos().z);
    }

    @ModifyVariable(method = "ensureCanWrite", at = @At("HEAD"), argsOnly = true)
    private BlockPos ringworld$localWriteCheck(BlockPos pos) {
        if (ringworld$regionGeometry == null) return pos;
        int x = (int) Math.floor(ringworld$regionGeometry.nearestImageX(pos.getX(), center.getPos().getMiddleBlockX()));
        int z = (int) Math.floor(ringworld$regionGeometry.nearestImageZ(pos.getZ(), center.getPos().getMiddleBlockZ()));
        return x == pos.getX() && z == pos.getZ() ? pos : new BlockPos(x, pos.getY(), z);
    }
}
