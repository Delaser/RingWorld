package dev.ringworld.client.mixin;

import dev.ringworld.RingWorldMod;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.chunk.RingPacketView;
import dev.ringworld.client.chunk.RingPendingChunkLight;
import dev.ringworld.client.chunk.RingClientChunkMapAccess;
import dev.ringworld.client.chunk.RingClientChunkMaps;
import dev.ringworld.world.RingAxisFlight;
import dev.ringworld.world.RingChunkCoordinates;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.ExternalChunkSpace;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ClientboundOpenSignEditorPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerLookAtPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheCenterPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Converts canonical chunk packets back into the nearest logical copy around
 * the client. The server can therefore store chunk 0 once while a traveller
 * at chunk 100 sees it immediately beyond the circumference seam.
 */
@Mixin(ClientPacketListener.class)
abstract class ClientPlayNetworkHandlerMixin {
    /**
     * A whole-chart jump cannot rely on the following canonical unload
     * packets: by then their X values are projected around the new player
     * position, so they no longer address chunks stored around the old
     * logical center. Explicitly evict that old client chart first. Small
     * center changes use vanilla's incremental unload/load path unchanged.
     */
    @Inject(method = "handleSetChunkCacheCenter", at = @At("HEAD"))
    private void ringworld$evictPreviousChunkChart(ClientboundSetChunkCacheCenterPacket packet,
                                                    CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        // This injection runs before vanilla's packet-thread guard. NeoForge
        // exposes that ordering because its block-entity model-data teardown
        // rejects work from Netty. The main-thread replay performs the re-key.
        if (!client.isSameThread()) return;
        RingGeometry geometry = ClientRingState.terrainGeometry();
        if (geometry == null || client.player == null || client.level == null) return;

        if (ExternalChunkSpace.owns(client.level, geometry, client.player.blockPosition())
                || ExternalChunkSpace.owns(client.level, geometry, packet.getX(), packet.getZ())) return;
        int nextX = mapChunkX(packet.getX(), packet.getZ(), false);
        rekeyClientChart(client, nextX, mapChunkZ(packet.getX(), packet.getZ(), false));
    }

    private void rekeyClientChart(Minecraft client, int nextX, int nextZ) {
        if (client.level == null) return;
        RingClientChunkMapAccess access = RingClientChunkMaps.get(client.level.getChunkSource());
        if (access == null) return;

        int viewDistance = client.options.renderDistance().get();
        int overlapDiameter = viewDistance * 2 + 2;
        if (Math.abs(nextX - access.ringworld$centerChunkX()) <= overlapDiameter
                && Math.abs(nextZ - access.ringworld$centerChunkZ()) <= overlapDiameter) return;

        int previousX = access.ringworld$centerChunkX();
        int previousZ = access.ringworld$centerChunkZ();
        access.ringworld$clearAllChunks();
        // Position packets and chunk-centre packets are separate. A large
        // teleport can deliver them in either order, so make the acceptance
        // window authoritative here instead of leaving it on the old chart.
        client.level.getChunkSource().updateViewCenter(nextX, nextZ);
        client.levelRenderer.needsUpdate();
        RingWorldMod.LOGGER.debug("Re-keyed client chunk chart from {},{} to {},{}",
                previousX, previousZ, nextX, nextZ);
    }

    /**
     * 1.21.1 has no position-sync packet carrying a compound movement value.
     * Its relative move packets decode from the entity's last absolute base,
     * so projecting the teleport base here keeps every following delta in the
     * same presentation chart.
     */
    @Redirect(
            method = "handleTeleportEntity",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/game/ClientboundTeleportEntityPacket;getX()D"))
    private double ringworld$projectEntityTeleportX(ClientboundTeleportEntityPacket packet) {
        Minecraft client = Minecraft.getInstance();
        double canonicalX = packet.getX();
        if (!client.isSameThread()) return canonicalX;
        RingGeometry geometry = ClientRingState.terrainGeometry();
        if (geometry == null || client.level == null || client.player == null) return canonicalX;
        if (ExternalChunkSpace.owns(client.level, geometry, (int) Math.floor(packet.getX()) >> 4,
                (int) Math.floor(packet.getZ()) >> 4)) return canonicalX;
        var entity = client.level.getEntity(packet.getId());
        if (entity instanceof net.minecraft.client.player.RemotePlayer remote
                && client.level.dimension() == net.minecraft.world.level.Level.OVERWORLD
                && !remote.isPassenger() && !remote.isVehicle()) {
            double arrival = RingAxisFlight.remoteArrivalX(
                    geometry, client.player.getX(), remote.getX(), canonicalX);
            if (Double.isFinite(arrival)) {
                // Establish the new interpolation origin before vanilla sets both
                // its delta decoder base and lerp target from this same packet.
                remote.moveTo(arrival, packet.getY(), packet.getZ(),
                        packet.getyRot() * (360f / 256f), packet.getxRot() * (360f / 256f));
                return arrival;
            }
        }
        double referenceX = entity == null ? client.player.getX() : entity.getX();
        return geometry.nearestImageX(canonicalX, referenceX);
    }

    @Redirect(
            method = "handleTeleportEntity",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/game/ClientboundTeleportEntityPacket;getZ()D"))
    private double ringworld$projectEntityTeleportZ(ClientboundTeleportEntityPacket packet) {
        Minecraft client = Minecraft.getInstance();
        double canonicalZ = packet.getZ();
        if (!client.isSameThread()) return canonicalZ;
        RingGeometry geometry = ClientRingState.terrainGeometry();
        if (geometry == null || client.level == null || client.player == null) return canonicalZ;
        if (ExternalChunkSpace.owns(client.level, geometry, (int) Math.floor(packet.getX()) >> 4,
                (int) Math.floor(packet.getZ()) >> 4)) return canonicalZ;
        var entity = client.level.getEntity(packet.getId());
        double referenceZ = entity == null ? client.player.getZ() : entity.getZ();
        return geometry.nearestImageZ(canonicalZ, referenceZ);
    }

    /** Keep authoritative vehicle corrections in the rider's current visual chart. */
    @Redirect(
            method = "handleMoveVehicle",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/game/ClientboundMoveVehiclePacket;getX()D"))
    private double ringworld$projectVehicleCorrectionX(ClientboundMoveVehiclePacket packet) {
        Minecraft client = Minecraft.getInstance();
        double canonicalX = packet.getX();
        if (!client.isSameThread()) return canonicalX;
        RingGeometry geometry = ClientRingState.terrainGeometry();
        if (geometry == null || client.player == null) return canonicalX;
        if (ExternalChunkSpace.owns(client.level, geometry, client.player.getRootVehicle().blockPosition())
                || ExternalChunkSpace.owns(client.level, geometry, (int) Math.floor(packet.getX()) >> 4,
                        (int) Math.floor(packet.getZ()) >> 4)) return canonicalX;
        return geometry.nearestImageX(canonicalX, client.player.getRootVehicle().getX());
    }

    @Redirect(
            method = "handleMoveVehicle",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/game/ClientboundMoveVehiclePacket;getZ()D"))
    private double ringworld$projectVehicleCorrectionZ(ClientboundMoveVehiclePacket packet) {
        Minecraft client = Minecraft.getInstance();
        double canonicalZ = packet.getZ();
        if (!client.isSameThread()) return canonicalZ;
        RingGeometry geometry = ClientRingState.terrainGeometry();
        if (geometry == null || client.player == null) return canonicalZ;
        if (ExternalChunkSpace.owns(client.level, geometry, client.player.getRootVehicle().blockPosition())
                || ExternalChunkSpace.owns(client.level, geometry, (int) Math.floor(packet.getX()) >> 4,
                        (int) Math.floor(packet.getZ()) >> 4)) return canonicalZ;
        return geometry.nearestImageZ(canonicalZ, client.player.getRootVehicle().getZ());
    }

    /** Keep the client chunk chart aligned with explicit server teleports. */
    @ModifyVariable(method = "handleMovePlayer", at = @At("HEAD"), argsOnly = true)
    private ClientboundPlayerPositionPacket ringworld$logicalTeleport(ClientboundPlayerPositionPacket packet) {
        Minecraft client = Minecraft.getInstance();
        // @ModifyVariable(HEAD) precedes PacketUtils.ensureRunningOnSameThread.
        // Leave the network-thread packet untouched; vanilla queues it, then
        // this hook projects and re-keys it on the render thread.
        if (!client.isSameThread()) return packet;
        LocalPlayer player = client.player;
        RingGeometry geometry = ClientRingState.terrainGeometry();
        if (geometry == null || player == null) return packet;

        // The server target is canonical, but the client must stay on the
        // nearest periodic image. Applying a seam-adjacent command target as
        // raw canonical X can make a two-block teleport look C blocks long,
        // clear the client chart, and discard chunks that the server still
        // considers continuously watched.
        Set<RelativeMovement> relatives = packet.getRelativeArguments();
        double targetX = relatives.contains(RelativeMovement.X)
                ? player.getX() + packet.getX() : packet.getX();
        double targetZ = relatives.contains(RelativeMovement.Z)
                ? player.getZ() + packet.getZ() : packet.getZ();
        // Preserve the original packet and its relative flags if the resolved
        // destination or the temporary reference belongs to a private plot.
        if (ExternalChunkSpace.owns(client.level, geometry, (int) Math.floor(targetX) >> 4,
                (int) Math.floor(targetZ) >> 4)
                || ExternalChunkSpace.owns(client.level, geometry, player.blockPosition())) return packet;
        double presentationX = geometry.nearestImageX(targetX, player.getX());
        double presentationZ = geometry.nearestImageZ(targetZ, player.getZ());
        if (presentationX != targetX || presentationZ != targetZ) {
            EnumSet<RelativeMovement> projectedRelatives = relatives.isEmpty()
                    ? EnumSet.noneOf(RelativeMovement.class)
                    : EnumSet.copyOf(relatives);
            projectedRelatives.remove(RelativeMovement.X);
            projectedRelatives.remove(RelativeMovement.Z);
            packet = new ClientboundPlayerPositionPacket(
                    presentationX, packet.getY(), presentationZ,
                    packet.getYRot(), packet.getXRot(),
                    Set.copyOf(projectedRelatives), packet.getId());
            targetX = presentationX;
            targetZ = presentationZ;
        }
        rekeyClientChart(client,
                Math.floorDiv((int) Math.floor(targetX), 16),
                Math.floorDiv((int) Math.floor(targetZ), 16));
        // Natural seam folds do not use this packet. Explicit commands,
        // portals and respawns remain server-authoritative while using the
        // equivalent presentation image nearest the current camera.
        return packet;
    }

    @Redirect(
            method = "handleLevelChunkWithLight",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundLevelChunkWithLightPacket;getX()I"))
    private int ringworld$mapChunkDataX(ClientboundLevelChunkWithLightPacket packet) {
        return mapChunkX(packet.getX(), packet.getZ());
    }

    @Redirect(
            method = "handleLevelChunkWithLight",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundLevelChunkWithLightPacket;getZ()I"))
    private int ringworld$mapChunkDataZ(ClientboundLevelChunkWithLightPacket packet) {
        return mapChunkZ(packet.getX(), packet.getZ());
    }

    // Keep the vanilla FIFO for streaming. A block edit can overtake queued
    // lighting in 1.20.1, so index all three packet kinds by their chart key.
    @Unique
    private void ringworld$queueLight(ClientLevel level, Runnable work, int x, int z) {
        if (ClientRingState.terrainGeometry() == null) {
            level.queueLightUpdate(work);
            return;
        }
        long key = ChunkPos.asLong(mapChunkX(x, z), mapChunkZ(x, z));
        level.queueLightUpdate(((RingPendingChunkLight.Owner) level).ringworld$pendingLight().schedule(key, work));
    }

    @Redirect(method = "handleLevelChunkWithLight", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;queueLightUpdate(Ljava/lang/Runnable;)V"))
    private void ringworld$queueFullLight(ClientLevel level, Runnable work, ClientboundLevelChunkWithLightPacket packet) {
        ringworld$queueLight(level, work, packet.getX(), packet.getZ());
    }

    @Redirect(method = "handleLightUpdatePacket", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;queueLightUpdate(Ljava/lang/Runnable;)V"))
    private void ringworld$queueDeltaLight(ClientLevel level, Runnable work, ClientboundLightUpdatePacket packet) {
        ringworld$queueLight(level, work, packet.getX(), packet.getZ());
    }

    @Redirect(method = "queueLightRemoval", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;queueLightUpdate(Ljava/lang/Runnable;)V"))
    private void ringworld$queueRemovalLight(ClientLevel level, Runnable work, ClientboundForgetLevelChunkPacket packet) {
        ringworld$queueLight(level, work, packet.getX(), packet.getZ());
    }

    /** Incremental light packets arrive independently of full chunk data. */
    @Redirect(
            method = "handleLightUpdatePacket",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundLightUpdatePacket;getX()I"))
    private int ringworld$mapLightUpdateX(ClientboundLightUpdatePacket packet) {
        return mapChunkX(packet.getX(), packet.getZ());
    }

    @Redirect(
            method = "handleLightUpdatePacket",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundLightUpdatePacket;getZ()I"))
    private int ringworld$mapLightUpdateZ(ClientboundLightUpdatePacket packet) {
        return mapChunkZ(packet.getX(), packet.getZ());
    }

    /** Keep biome-only refreshes on the same client chart as their chunks. */
    @ModifyVariable(method = "handleChunksBiomes", at = @At("HEAD"), argsOnly = true)
    private ClientboundChunksBiomesPacket ringworld$mapChunkBiomeData(ClientboundChunksBiomesPacket packet) {
        Minecraft client = Minecraft.getInstance();
        if (!client.isSameThread()) return packet;
        RingGeometry geometry = ClientRingState.terrainGeometry();
        if (geometry == null || client.player == null) return packet;
        List<ClientboundChunksBiomesPacket.ChunkBiomeData> mapped = packet.chunkBiomeData().stream()
                .map(data -> new ClientboundChunksBiomesPacket.ChunkBiomeData(
                        new ChunkPos(mapChunkX(data.pos().x, data.pos().z), mapChunkZ(data.pos().x, data.pos().z)), data.buffer()))
                .toList();
        return new ClientboundChunksBiomesPacket(mapped);
    }

    /** Keep ClientChunkManager's acceptance window on the same presentation chart. */
    @Redirect(
            method = "handleSetChunkCacheCenter",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundSetChunkCacheCenterPacket;getX()I"))
    private int ringworld$mapChunkCenterX(ClientboundSetChunkCacheCenterPacket packet) {
        return mapChunkX(packet.getX(), packet.getZ(), false);
    }

    @Redirect(
            method = "handleSetChunkCacheCenter",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundSetChunkCacheCenterPacket;getZ()I"))
    private int ringworld$mapChunkCenterZ(ClientboundSetChunkCacheCenterPacket packet) {
        return mapChunkZ(packet.getX(), packet.getZ(), false);
    }

    @Redirect(
            method = {"handleForgetLevelChunk", "queueLightRemoval"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundForgetLevelChunkPacket;getX()I"))
    private int ringworld$mapUnloadChunk(ClientboundForgetLevelChunkPacket packet) {
        return mapChunkX(packet.getX(), packet.getZ());
    }

    @Redirect(
            method = {"handleForgetLevelChunk", "queueLightRemoval"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundForgetLevelChunkPacket;getZ()I"))
    private int ringworld$mapUnloadChunkZ(ClientboundForgetLevelChunkPacket packet) {
        return mapChunkZ(packet.getX(), packet.getZ());
    }

    @Redirect(
            method = "handleChunkBlocksUpdate",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundSectionBlocksUpdatePacket;runUpdates(Ljava/util/function/BiConsumer;)V"))
    private void ringworld$mapChunkDelta(ClientboundSectionBlocksUpdatePacket packet,
                                         BiConsumer<BlockPos, BlockState> consumer) {
        packet.runUpdates((pos, state) -> {
            RingGeometry geometry = ClientRingState.terrainGeometry();
            Minecraft client = Minecraft.getInstance();
            if (geometry == null || client.player == null || ExternalChunkSpace.owns(client.level, geometry, pos)) {
                consumer.accept(pos, state);
                return;
            }
            double nearestX = geometry.nearestImageX(pos.getX(), client.player.getX());
            BlockPos mapped = new BlockPos((int) Math.floor(nearestX), pos.getY(), (int) Math.floor(mapZ(pos.getZ())));
            if (!System.getProperty("ringworld.multiplayerTestRole", "").isEmpty()
                    && pos.getX() == 1 && pos.getY() == 119 && pos.getZ() == 0) {
                RingWorldMod.LOGGER.info("[multiplayer:{}] seam block delta {} -> {} state={} playerX={}",
                        System.getProperty("ringworld.multiplayerTestRole"), pos, mapped,
                        state.getBlock(), client.player.getX());
            }
            consumer.accept(mapped, state);
        });
    }

    @Redirect(
            method = "handleBlockUpdate",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundBlockUpdatePacket;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos ringworld$mapBlockUpdate(ClientboundBlockUpdatePacket packet) {
        BlockPos mapped = mapBlockPos(packet.getPos());
        if (!System.getProperty("ringworld.multiplayerTestRole", "").isEmpty()
                && packet.getPos().equals(new BlockPos(1, 119, 0))) {
            Minecraft client = Minecraft.getInstance();
            RingWorldMod.LOGGER.info("[multiplayer:{}] seam block update {} -> {} state={} playerX={}",
                    System.getProperty("ringworld.multiplayerTestRole"), packet.getPos(), mapped,
                    packet.getBlockState().getBlock(), client.player == null ? Double.NaN : client.player.getX());
        }
        return mapped;
    }

    @Redirect(
            method = "handleBlockEntityData",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundBlockEntityDataPacket;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos ringworld$mapBlockEntityUpdate(ClientboundBlockEntityDataPacket packet) {
        return mapBlockPos(packet.getPos());
    }

    /** The sign screen immediately resolves this position back to its block entity. */
    @Redirect(
            method = "handleOpenSignEditor",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/game/ClientboundOpenSignEditorPacket;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos ringworld$mapOpenSignEditor(ClientboundOpenSignEditorPacket packet) {
        return mapBlockPos(packet.getPos());
    }

    @Redirect(
            method = "handleBlockDestruction",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundBlockDestructionPacket;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos ringworld$mapBlockBreakingProgress(ClientboundBlockDestructionPacket packet) {
        return mapBlockPos(packet.getPos());
    }

    @Redirect(
            method = "handleBlockEvent",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/game/ClientboundBlockEventPacket;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos ringworld$mapBlockEvent(ClientboundBlockEventPacket packet) {
        return mapBlockPos(packet.getPos());
    }

    @Redirect(
            method = "handleLevelEvent",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/game/ClientboundLevelEventPacket;getPos()Lnet/minecraft/core/BlockPos;"))
    private BlockPos ringworld$mapWorldEvent(ClientboundLevelEventPacket packet) {
        return mapBlockPos(packet.getPos());
    }

    @ModifyVariable(method = "handleParticleEvent", at = @At("HEAD"), argsOnly = true)
    private ClientboundLevelParticlesPacket ringworld$mapParticle(ClientboundLevelParticlesPacket packet) {
        if (!Minecraft.getInstance().isSameThread()) return packet;
        double x = mapX(packet.getX());
        if (x == packet.getX() && mapZ(packet.getZ()) == packet.getZ()) return packet;
        return new ClientboundLevelParticlesPacket(packet.getParticle(), packet.isOverrideLimiter(),
                x, packet.getY(), mapZ(packet.getZ()), packet.getXDist(), packet.getYDist(), packet.getZDist(),
                packet.getMaxSpeed(), packet.getCount());
    }

    @Redirect(
            method = "handleExplosion",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/game/ClientboundExplodePacket;getX()D"))
    private double ringworld$mapExplosionX(ClientboundExplodePacket packet) {
        return mapX(packet.getX());
    }

    @Redirect(
            method = "handleExplosion",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/game/ClientboundExplodePacket;getZ()D"))
    private double ringworld$mapExplosionZ(ClientboundExplodePacket packet) {
        return mapZ(packet.getZ());
    }

    @Redirect(
            method = "handleExplosion",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/game/ClientboundExplodePacket;getToBlow()Ljava/util/List;"))
    private List<BlockPos> ringworld$mapExplosionBlocks(ClientboundExplodePacket packet) {
        return packet.getToBlow().stream().map(this::mapBlockPos).toList();
    }

    @ModifyVariable(method = "handleSoundEvent", at = @At("HEAD"), argsOnly = true)
    private ClientboundSoundPacket ringworld$mapSound(ClientboundSoundPacket packet) {
        if (!Minecraft.getInstance().isSameThread()) return packet;
        double x = mapX(packet.getX());
        if (x == packet.getX() && mapZ(packet.getZ()) == packet.getZ()) return packet;
        return new ClientboundSoundPacket(packet.getSound(), packet.getSource(), x, packet.getY(), mapZ(packet.getZ()),
                packet.getVolume(), packet.getPitch(), packet.getSeed());
    }

    /** Preserve the apparent source direction for position-only damage sources. */
    @ModifyVariable(method = "handleDamageEvent", at = @At("HEAD"), argsOnly = true)
    private ClientboundDamageEventPacket ringworld$mapDamageSource(ClientboundDamageEventPacket packet) {
        Minecraft client = Minecraft.getInstance();
        if (!client.isSameThread()) return packet;
        Optional<Vec3> source = packet.sourcePosition();
        if (source.isEmpty()) return packet;
        RingGeometry geometry = ClientRingState.terrainGeometry();
        if (geometry == null || client.level == null || client.player == null) return packet;
        Vec3 position = source.get();
        var damagedEntity = client.level.getEntity(packet.entityId());
        double referenceX = damagedEntity == null ? client.player.getX() : damagedEntity.getX();
        double logicalX = geometry.nearestImageX(position.x, referenceX);
        if (logicalX == position.x && mapZ(position.z) == position.z) return packet;
        return new ClientboundDamageEventPacket(packet.entityId(), packet.sourceTypeId(),
                packet.sourceCauseId(), packet.sourceDirectId(),
                Optional.of(new Vec3(logicalX, position.y, mapZ(position.z))));
    }

    /** `/look` coordinate targets and entity anchors share this resolved position path. */
    @Redirect(
            method = "handleLookAt",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/game/ClientboundPlayerLookAtPacket;getPosition(Lnet/minecraft/world/level/Level;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 ringworld$mapLookTarget(ClientboundPlayerLookAtPacket packet,
                                         net.minecraft.world.level.Level level) {
        Vec3 position = packet.getPosition(level);
        double logicalX = mapX(position.x);
        return logicalX == position.x && mapZ(position.z) == position.z ? position : new Vec3(logicalX, position.y, mapZ(position.z));
    }

    private BlockPos mapBlockPos(BlockPos canonicalPos) {
        RingGeometry geometry = ClientRingState.terrainGeometry();
        Minecraft client = Minecraft.getInstance();
        if (geometry == null || client.player == null || ExternalChunkSpace.owns(client.level, geometry, canonicalPos)) return canonicalPos;
        if (client.getCameraEntity() instanceof dev.ringworld.world.RingCameraSpace.Secondary)
            return RingPacketView.payload(client, geometry, canonicalPos.getX() >> 4, canonicalPos.getZ() >> 4)
                    .block(geometry, canonicalPos);
        double nearestX = geometry.nearestImageX(canonicalPos.getX(), client.player.getX());
        return new BlockPos((int) Math.floor(nearestX), canonicalPos.getY(), (int) Math.floor(mapZ(canonicalPos.getZ())));
    }

    private double mapZ(double canonicalZ) {
        RingGeometry geometry = ClientRingState.terrainGeometry();
        Minecraft client = Minecraft.getInstance();
        if (geometry == null || client.player == null) return canonicalZ;
        return geometry.nearestImageZ(canonicalZ, client.player.getZ());
    }

    private int mapChunkZ(int canonicalX, int canonicalZ) {
        return mapChunkZ(canonicalX, canonicalZ, true);
    }

    private int mapChunkZ(int canonicalX, int canonicalZ, boolean payload) {
        RingGeometry geometry = ClientRingState.terrainGeometry();
        Minecraft client = Minecraft.getInstance();
        if (geometry == null || client.player == null) return canonicalZ;
        if (ExternalChunkSpace.owns(client.level, geometry, canonicalX, canonicalZ)) return canonicalZ;
        if (payload) return RingPacketView.payload(client, geometry, canonicalX, canonicalZ).chunkZ(geometry, canonicalZ);
        return geometry.nearestChunkZ(canonicalZ, Math.floorDiv((int) Math.floor(client.player.getZ()), 16));
    }

    private double mapX(double canonicalX) {
        RingGeometry geometry = ClientRingState.terrainGeometry();
        Minecraft client = Minecraft.getInstance();
        if (geometry == null || client.player == null) return canonicalX;
        return geometry.nearestImageX(canonicalX, client.player.getX());
    }

    private int mapChunkX(int canonicalChunkX, int canonicalChunkZ) {
        return mapChunkX(canonicalChunkX, canonicalChunkZ, true);
    }

    private int mapChunkX(int canonicalChunkX, int canonicalChunkZ, boolean payload) {
        RingGeometry geometry = ClientRingState.terrainGeometry();
        Minecraft client = Minecraft.getInstance();
        if (geometry == null || client.player == null) return canonicalChunkX;
        if (ExternalChunkSpace.owns(client.level, geometry, canonicalChunkX, canonicalChunkZ)) return canonicalChunkX;
        if (payload) return RingPacketView.payload(client, geometry, canonicalChunkX, canonicalChunkZ).chunkX(geometry, canonicalChunkX);
        return RingChunkCoordinates.nearestImageChunkX(canonicalChunkX,
                Math.floorDiv((int) Math.floor(client.player.getX()), 16), geometry);
    }
}
