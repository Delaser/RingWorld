package dev.ringworld.mixin;

import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingChunkCoordinates;
import dev.ringworld.world.RingChunkLevelContext;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTicketStorageAccess;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.TicketStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Makes every server chunk acquisition use the canonical circumference chunk.
 * This is deliberately below the entity layer so chunk tickets, chunk-status
 * dependencies, and worldgen neighbour reads use the same ring topology.
 */
@Mixin(ServerChunkCache.class)
abstract class ServerChunkManagerMixin implements RingTicketStorageAccess {
    @Shadow @Final private TicketStorage ticketStorage;

    @Override public void ringworld$bindTickets(RingGeometry geometry) {
        ((RingTicketStorageAccess) ticketStorage).ringworld$bindTickets(geometry);
    }

    @ModifyVariable(
            method = {"getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
                    "getChunkNow(II)Lnet/minecraft/world/level/chunk/LevelChunk;"},
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int ringworld$canonicalChunkX(int chunkX) {
        Level world = ((ServerChunkCache) (Object) this).getLevel();
        if (!(world instanceof ServerLevel serverWorld) || !RingWorldServer.periodic(serverWorld)) {
            return chunkX;
        }
        RingGeometry geometry = RingWorldServer.geometryFor(serverWorld);
        return RingChunkCoordinates.wrapChunkX(chunkX, geometry);
    }

    @ModifyVariable(method = {"getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;",
            "getChunkNow(II)Lnet/minecraft/world/level/chunk/LevelChunk;"},
            at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private int ringworld$canonicalChunkZ(int z) {
        Level world = ((ServerChunkCache)(Object)this).getLevel();
        if (!(world instanceof ServerLevel server) || world.dimension() != Level.NETHER) return z;
        var ring = RingWorldServer.geometryFor(server);
        return ring == null ? z : ring.wrapChunkZ(z);
    }

    /** Canonicalize world-facing holder lookups without touching generation's internal holder graph. */
    @ModifyVariable(method = "getVisibleChunkIfPresent", at = @At("HEAD"), argsOnly = true)
    private long ringworld$canonicalHolderLookup(long packedPos) {
        Level world = ((ServerChunkCache) (Object) this).getLevel();
        if (!(world instanceof ServerLevel serverWorld) || !RingWorldServer.periodic(serverWorld)) {
            return packedPos;
        }
        ChunkPos pos = ChunkPos.unpack(packedPos);
        RingGeometry geometry = RingWorldServer.geometryFor(serverWorld);
        return ChunkPos.pack(RingChunkCoordinates.wrapChunkX(pos.x(), geometry), geometry.wrapChunkZ(pos.z()));
    }

    /** Every external ticket source must enter the finite canonical graph. */
    @ModifyVariable(
            method = {
                    "addTicket(Lnet/minecraft/server/level/Ticket;Lnet/minecraft/world/level/ChunkPos;)V",
                    "addTicketAndLoadWithRadius",
                    "addTicketWithRadius(Lnet/minecraft/server/level/TicketType;Lnet/minecraft/world/level/ChunkPos;I)V",
                    "removeTicketWithRadius",
                    "updateChunkForced"
            },
            at = @At("HEAD"), argsOnly = true)
    private ChunkPos ringworld$canonicalTicketPosition(ChunkPos pos) {
        Level world = ((ServerChunkCache) (Object) this).getLevel();
        if (!(world instanceof ServerLevel serverWorld) || !RingWorldServer.periodic(serverWorld)) {
            return pos;
        }
        RingGeometry geometry = RingWorldServer.geometryFor(serverWorld);
        return new ChunkPos(RingChunkCoordinates.wrapChunkX(pos.x(), geometry), geometry.wrapChunkZ(pos.z()));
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
        return RingChunkLevelContext.run(geometry, () -> manager.runAllUpdates(loadingManager));
    }
}
