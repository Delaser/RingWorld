package dev.ringworld.platform.neoforge.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingChunkFilter;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Some controllers allocate a second view rather than replacing the operator's view. */
@Pseudo
@Mixin(targets = "com.railwayteam.railways.content.conductor.ConductorEntity", remap = false)
abstract class RailCameraWindowMixin implements dev.ringworld.world.RingCameraSpace.Secondary {
    // The camera packet resolves an entity id once. A distant conductor only becomes
    // trackable when startViewing grants the camera, so run the ordinary pairing
    // decision after that grant and before sending the id. Never force a spawn.
    @Inject(method = "startViewing(Lnet/minecraft/server/level/ServerPlayer;)Z",
            at = @At(value = "NEW", target = "com/railwayteam/railways/util/packet/SetCameraViewPacket"),
            require = 0)
    private void ringworld$pairBeforeView(ServerPlayer viewer, CallbackInfoReturnable<Boolean> cir) {
        ServerLevel world = viewer.serverLevel();
        Entity eye = viewer.getCamera();
        if (eye != (Object) this || eye.level() != world || eye.isRemoved()
                || !RingWorldServer.periodic(world) || world.getEntity(eye.getId()) != eye) return;
        var trackers = ((CameraTrackers) (Object) world.getChunkSource().chunkMap).ringworld$cameraTrackers();
        if (trackers.get(eye.getId()) instanceof CameraPairing pairing) {
            pairing.ringworld$updateCameraViewer(viewer);
        }
    }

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
