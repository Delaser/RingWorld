package dev.ringworld.platform.neoforge.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingChunkFilter;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Some controllers allocate a second view rather than replacing the operator's view. */
@Pseudo
@Mixin(targets = "com.railwayteam.railways.content.conductor.ConductorEntity", remap = false)
abstract class RailCameraWindowMixin implements dev.ringworld.world.RingCameraSpace.Secondary {
    @ModifyReturnValue(method = {
            "getCameraChunks()Lnet/minecraft/server/level/ChunkTrackingView;",
            "getOldCameraChunks()Lnet/minecraft/server/level/ChunkTrackingView;"
    }, at = @At("RETURN"), require = 0)
    private ChunkTrackingView ringworld$cameraWindow(ChunkTrackingView view) {
        if (!(view instanceof ChunkTrackingView.Positioned placed)
                || !((Object) this instanceof Entity eye) || !(eye.level() instanceof ServerLevel world)
                || !RingWorldServer.periodic(world)) return view;
        return new RingChunkFilter(placed.center(), placed.viewDistance(), RingWorldServer.geometryFor(world));
    }
}
