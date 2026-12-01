package dev.ringworld.platform.forge;

import dev.ringworld.server.RingWorldProductionLifecycleTest;
import dev.ringworld.server.HeadlessPrewarmCoordinator;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.server.RingWorldStrongholdTest;
import dev.ringworld.server.RingTerrainAtlasServer;
import dev.ringworld.net.RingServerPlay;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.TickEvent;

/** Forge 47 lifecycle adapter for the loader-neutral authoritative server core. */
public final class ForgeRingWorldServer {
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
    public void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (event.level instanceof ServerLevel world) {
            RingWorldServer.tickRingWorld(world);
            if (RingWorldServer.isOverworld(world)) RingTerrainAtlasServer.tick(world);
        }
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        HeadlessPrewarmCoordinator.tick(event.getServer());
        RingServerPlay.expireAcknowledgements(event.getServer());
        RingWorldProductionLifecycleTest.tick(event.getServer());
        RingWorldStrongholdTest.tick(event.getServer());
    }

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            // placeNewPlayer owns the normal early admission boundary. Retain
            // this event check as a defensive fallback for alternate login
            // paths while keeping one rejection policy and message.
            if (ForgeHeadlessPlayerAdmission.rejectIfActive(player)) return;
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
            RingServerPlay.disconnect(player);
        }
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        RingTerrainAtlasServer.registerCommands(event.getDispatcher());
    }
}
