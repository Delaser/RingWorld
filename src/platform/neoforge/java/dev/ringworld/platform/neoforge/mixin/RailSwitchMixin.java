package dev.ringworld.platform.neoforge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.simibubi.create.content.trains.graph.TrackNodeLocation;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610CarriageCoordinates;
import dev.ringworld.server.RingNether;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingGeometry;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Compare incoming and outgoing switch directions without changing graph or edge-point identity. */
@Pseudo
@Mixin(targets = "com.railwayteam.railways.content.switches.TrackSwitch", remap = false)
abstract class RailSwitchMixin {
    @WrapOperation(method = {"updateExits", "sortExits", "/^lambda[$]sortExits[$][0-9]+$/"}, at = {
            @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;getLocation()Lnet/minecraft/world/phys/Vec3;")
    }, require = 0)
    private Vec3 ringworld$localEndpoints(TrackNodeLocation owner, Operation<Vec3> original,
            @Share("first") LocalRef<Vec3> first,
            @Share("node") LocalRef<TrackNodeLocation> node) {
        return ringworld$pair(owner, original, first, node);
    }

    @WrapOperation(method = "/^lambda[$]updateExits[$][0-9]+$/", at = {
            @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;getLocation()Lnet/minecraft/world/phys/Vec3;")
    }, require = 0)
    private static Vec3 ringworld$filterExit(TrackNodeLocation owner, Operation<Vec3> original,
            @Share("first") LocalRef<Vec3> first,
            @Share("node") LocalRef<TrackNodeLocation> node) {
        return ringworld$pair(owner, original, first, node);
    }

    @Unique
    private static Vec3 ringworld$pair(TrackNodeLocation owner, Operation<Vec3> original, LocalRef<Vec3> first,
                                      LocalRef<TrackNodeLocation> node) {
        Vec3 point = original.call(owner);
        if (first.get() == null) {
            first.set(point);
            node.set(owner);
            return point;
        }
        Vec3 start = first.get();
        first.set(null);
        if (node.get().dimension != owner.dimension) return point;
        RingGeometry ring;
        if (owner.dimension == Level.NETHER) {
            ring = RingNether.forGraph();
        } else if (owner.dimension == Level.OVERWORLD) {
            var server = ServerLifecycleHooks.getCurrentServer();
            ring = server != null && server.isSameThread() ? RingWorldServer.geometryFor(server.overworld())
                    : FMLLoader.getDist() == Dist.CLIENT ? ClientRingState.geometry() : null;
        } else {
            return point;
        }
        return ring == null ? point : RingCreate610CarriageCoordinates.pointNear(point, start, ring);
    }
}
