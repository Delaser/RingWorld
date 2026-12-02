package dev.ringworld.platform.forge;

import dev.ringworld.RingWorldMod;
import dev.ringworld.server.HeadlessPrewarmCoordinator;
import dev.ringworld.server.RingAtlasPregenerationService;
import net.minecraftforge.common.extensions.IForgeBlockState;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingWorldConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.common.MinecraftForge;

/** Forge 47 bootstrap adapter for the shared RingWorld implementation. */
@Mod(RingWorldMod.MOD_ID)
public final class ForgeRingWorldMod {
    public ForgeRingWorldMod() {
        RingAtlasPregenerationService.configureBlockEmission((state, world, pos) ->
                ((IForgeBlockState) state).getLightEmission(world, pos));
        RingWorldConfig.configureDirectory(FMLPaths.CONFIGDIR.get());
        logLoadedConflicts();
        RingWorldConfig.load();
        ForgePlayChannels.INSTANCE.register();
        dev.ringworld.server.RingTerrainAtlasServer.configureTransport(ForgePlayChannels.INSTANCE);
        RingWorldServer.configurePreLoadRejectionHandler(HeadlessPrewarmCoordinator::recordPreLoadRejection);
        if (FMLEnvironment.dist.isClient()) {
            ForgeRingWorldClient.register(FMLJavaModLoadingContext.get().getModEventBus());
        }
        MinecraftForge.EVENT_BUS.register(new ForgeRingWorldServer());
        RingWorldMod.LOGGER.info("RingWorld Forge 47 platform bootstrap active");
    }

    private static void logLoadedConflicts() {
        var loadedIds = ModList.get().getMods().stream()
                .map(info -> info.getModId())
                .toList();
        for (var conflict : dev.ringworld.api.RingCompatibilityContract.findLoadedConflicts(loadedIds)) {
            RingWorldMod.LOGGER.error(
                    "Unsupported RingWorld combination detected: {} ({}): {}. "
                            + "Remove it before reporting RingWorld rendering or topology defects.",
                    conflict.displayName(), conflict.modId(), conflict.reason());
        }
    }
}
