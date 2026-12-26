package dev.ringworld.mixin;

import net.minecraft.world.level.chunk.ChunkStatus;
import dev.ringworld.world.RingChunkCoordinates;
import dev.ringworld.world.RingChunkLevelContext;
import dev.ringworld.world.RingGeometry;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.ExternalChunkSpace;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Makes every server chunk acquisition use the canonical circumference chunk.
 * This is deliberately below the entity layer so chunk tickets, chunk-status
 * dependencies, and worldgen neighbour reads use the same ring topology.
 */
@Mixin(ServerChunkCache.class)
abstract class ServerChunkManagerMixin {
    @org.spongepowered.asm.mixin.Shadow @org.spongepowered.asm.mixin.Final private DistanceManager distanceManager;

    @org.spongepowered.asm.mixin.injection.Inject(method = "<init>", at = @At("RETURN"))
    private void ringworld$attachTickets(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if (((ServerChunkCache) (Object) this).getLevel() instanceof ServerLevel level) {
            ((dev.ringworld.world.RingTicketSpace) distanceManager).ringworld$bindTicketWorld(level);
        }
    }

    @ModifyVariable(method = "getChunk(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int ringworld$requestedX(int chunkX, int originalX, int z, ChunkStatus status, boolean create) {
        return ringworld$canonicalChunkX(chunkX, z);
    }

    @ModifyVariable(method = "getChunkNow(II)Lnet/minecraft/world/level/chunk/LevelChunk;",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int ringworld$immediateX(int chunkX, int originalX, int z) {
        return ringworld$canonicalChunkX(chunkX, z);
    }

    @org.spongepowered.asm.mixin.Unique
    private int ringworld$canonicalChunkX(int chunkX, int z) {
        Level world = ((ServerChunkCache) (Object) this).getLevel();
        if (!(world instanceof ServerLevel serverWorld) || !RingWorldServer.periodic(serverWorld)) return chunkX;
        RingGeometry geometry = RingWorldServer.geometryFor(serverWorld);
        if (ExternalChunkSpace.owns(serverWorld, geometry, chunkX, z)) return chunkX;
        return RingChunkCoordinates.wrapChunkX(chunkX, geometry);
    }

    @ModifyVariable(method = "getChunk(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
            at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private int ringworld$requestedZ(int chunkZ, int x, int originalZ, ChunkStatus status, boolean create) {
        return ringworld$canonicalChunkZ(x, chunkZ);
    }

    @ModifyVariable(method = "getChunkNow(II)Lnet/minecraft/world/level/chunk/LevelChunk;",
            at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private int ringworld$immediateZ(int chunkZ, int x, int originalZ) {
        return ringworld$canonicalChunkZ(x, chunkZ);
    }

    @org.spongepowered.asm.mixin.Unique
    private int ringworld$canonicalChunkZ(int x, int chunkZ) {
        Level world = ((ServerChunkCache) (Object) this).getLevel();
        if (!(world instanceof ServerLevel serverWorld) || !RingWorldServer.periodic(serverWorld)) {
            return chunkZ;
        }
        RingGeometry geometry = RingWorldServer.geometryFor(serverWorld);
        if (ExternalChunkSpace.owns(serverWorld, geometry, x, chunkZ)) return chunkZ;
        return geometry.wrapChunkZ(chunkZ);
    }

    /** Canonicalize world-facing holder lookups without touching generation's internal holder graph. */
    @ModifyVariable(method = "getVisibleChunkIfPresent", at = @At("HEAD"), argsOnly = true)
    private long ringworld$canonicalHolderLookup(long packedPos) {
        Level world = ((ServerChunkCache) (Object) this).getLevel();
        if (!(world instanceof ServerLevel serverWorld) || !RingWorldServer.periodic(serverWorld)) {
            return packedPos;
        }
        ChunkPos pos = new ChunkPos(packedPos);
        RingGeometry geometry = RingWorldServer.geometryFor(serverWorld);
        if (ExternalChunkSpace.reservedForScheduling(serverWorld, geometry, pos.x, pos.z)) return packedPos;
        return ChunkPos.asLong(RingChunkCoordinates.wrapChunkX(pos.x, geometry), geometry.wrapChunkZ(pos.z));
    }

    /** Every external ticket source must enter the finite canonical graph. */
    @ModifyVariable(
            method = {
                    "addRegionTicket(Lnet/minecraft/server/level/TicketType;Lnet/minecraft/world/level/ChunkPos;ILjava/lang/Object;)V",
                    "removeRegionTicket(Lnet/minecraft/server/level/TicketType;Lnet/minecraft/world/level/ChunkPos;ILjava/lang/Object;)V",
                    "updateChunkForced(Lnet/minecraft/world/level/ChunkPos;Z)V"
            },
            at = @At("HEAD"), argsOnly = true)
    private ChunkPos ringworld$canonicalTicketPosition(ChunkPos pos) {
        Level world = ((ServerChunkCache) (Object) this).getLevel();
        if (!(world instanceof ServerLevel serverWorld) || !RingWorldServer.periodic(serverWorld)) {
            return pos;
        }
        RingGeometry geometry = RingWorldServer.geometryFor(serverWorld);
        if (ExternalChunkSpace.reservedForScheduling(serverWorld, geometry, pos.x, pos.z)) return pos;
        return new ChunkPos(RingChunkCoordinates.wrapChunkX(pos.x, geometry), geometry.wrapChunkZ(pos.z));
    }

    @Redirect(
            method = "runDistanceManagerUpdates",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/DistanceManager;runAllUpdates(Lnet/minecraft/server/level/ChunkMap;)Z"))
    private boolean ringworld$updatePeriodicChunkGraph(DistanceManager manager,
                                                       ChunkMap loadingManager) {
        Level world = ((ServerChunkCache) (Object) this).getLevel();
        if (!(world instanceof ServerLevel serverWorld) || !RingWorldServer.periodic(serverWorld)) {
            if (RingChunkLevelContext.activeGeometry() == null) return manager.runAllUpdates(loadingManager);
            return RingChunkLevelContext.run(null, () -> manager.runAllUpdates(loadingManager));
        }
        RingGeometry geometry = RingWorldServer.geometryFor(serverWorld);
        return RingChunkLevelContext.run(serverWorld, geometry, () -> manager.runAllUpdates(loadingManager));
    }
}
