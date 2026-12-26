package dev.ringworld.compat.create608.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.simibubi.create.content.trains.graph.TrackNodeLocation;
import dev.ringworld.compat.create608.RingCreate608ClientLevelIdentity;
import dev.ringworld.server.RingNether;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingGeometry;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Compare incoming and outgoing switch directions without changing graph or edge-point identity. */
@Pseudo
@Mixin(targets = "com.railwayteam.railways.content.switches.TrackSwitch", remap = false)
abstract class RailSwitchMixin {
    @WrapOperation(method = {"updateExits", "sortExits", "lambda$sortExits$1"}, at = {
            @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;getLocation()Lnet/minecraft/world/phys/Vec3;"),
            @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;getLocation()Lnet/minecraft/class_243;")
    }, require = 0)
    private Vec3 ringworld$localEndpoints(TrackNodeLocation owner, Operation<Vec3> original,
            @Share("first") LocalRef<Vec3> first,
            @Share("node") LocalRef<TrackNodeLocation> node) {
        return ringworld$pair(owner, original, first, node);
    }

    @WrapOperation(method = "lambda$updateExits$0", at = {
            @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;getLocation()Lnet/minecraft/world/phys/Vec3;"),
            @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;getLocation()Lnet/minecraft/class_243;")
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
            ring = RingWorldServer.overworldGeometryOnServerThread();
            if (ring == null) ring = RingCreate608ClientLevelIdentity.geometry();
        } else {
            return point;
        }
        if (ring == null) return point;
        double x = ring.nearestImageX(point.x, start.x);
        double z = ring.nearestImageZ(point.z, start.z);
        return x == point.x && z == point.z ? point : new Vec3(x, point.y, z);
    }
}
