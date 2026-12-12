package dev.ringworld.platform.neoforge;

import dev.ringworld.server.RingWorldProductionLifecycleTest;
import dev.ringworld.server.HeadlessPrewarmCoordinator;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.server.RingWorldStrongholdTest;
import dev.ringworld.server.RingTerrainAtlasServer;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610BootFixture;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrainGraphFixture;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** NeoForge lifecycle adapter for the loader-neutral authoritative server core. */
public final class NeoForgeRingWorldServer {
    @SubscribeEvent
    public void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel world) {
            try {
                RingWorldServer.attachWorldGeometry(world);
                if (RingWorldServer.isOverworld(world)) {
                    boolean headless = HeadlessPrewarmCoordinator.suppressesBackgroundAutostart(world.getServer());
                    RingTerrainAtlasServer.load(world, !headless);
                    if (headless) HeadlessPrewarmCoordinator.start(world);
                }
            } catch (Throwable failure) {
                if (RingWorldServer.isOverworld(world) && HeadlessPrewarmCoordinator.requested(world.getServer())) {
                    HeadlessPrewarmCoordinator.failStartup(world.getServer(), world, failure);
                    return;
                }
                throw failure;
            }
        }
    }

    @SubscribeEvent
    public void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel world) {
            RingTerrainAtlasServer.unload(world);
            RingWorldServer.onLevelUnloaded(world);
        }
    }

    @SubscribeEvent
    public void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel world
                && event.getChunk() instanceof LevelChunk chunk) {
            if (RingWorldServer.isOverworld(world)) {
                RingTerrainAtlasServer.captureLoadedChunk(world, chunk);
            }
            RingWorldServer.onChunkLoaded(world, chunk);
        }
    }

    @SubscribeEvent
    public void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel world) {
            RingWorldServer.tickRingWorld(world);
            if (RingWorldServer.isOverworld(world)) RingTerrainAtlasServer.tick(world);
        }
    }

    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        RingCreate610TrainGraphFixture.tick(event.getServer());
        RingCreate610BootFixture.tick(event.getServer());
        HeadlessPrewarmCoordinator.tick(event.getServer());
        NeoForgeRingWorldNetworking.expireAcknowledgements(event.getServer());
        RingWorldProductionLifecycleTest.tick(event.getServer());
        RingWorldStrongholdTest.tick(event.getServer());
    }

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            // placeNewPlayer owns the normal early admission boundary. Retain
            // this event check as a defensive fallback for alternate login
            // paths while keeping one rejection policy and message.
            if (NeoForgeHeadlessPlayerAdmission.rejectIfActive(player)) return;
            RingWorldServer.onPlayerJoined(player);
        }
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        RingTerrainAtlasServer.serverStopping(event.getServer());
        HeadlessPrewarmCoordinator.serverStopping(event.getServer());
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent event) {
        RingWorldServer.onServerStopped(event.getServer());
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            NeoForgeRingWorldNetworking.clear(player);
            RingTerrainAtlasServer.clearPlayer(player);
        }
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        RingTerrainAtlasServer.registerCommands(event.getDispatcher());
    }
}
