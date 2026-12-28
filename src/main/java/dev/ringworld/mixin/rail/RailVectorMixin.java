package dev.ringworld.mixin.rail;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.ringworld.world.RingTrackSpace;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/** Read each edge or junction direction in one chart. Never modify a graph key. */
@Pseudo
@Mixin(targets = {
        "com.zurrtum.create.content.trains.graph.TrackEdge",
        "com.simibubi.create.content.trains.graph.TrackEdge",
        "com.railwayteam.railways.content.switches.TrackSwitch"
}, remap = false)
abstract class RailVectorMixin {
    @WrapOperation(method = {"getLength", "getPosition", "updateExits", "sortExits", "/^lambda[$]sortExits[$][0-9]+$/"}, at = {
            @At(value = "INVOKE", target = "Lcom/zurrtum/create/content/trains/graph/TrackNodeLocation;getLocation()Lnet/minecraft/world/phys/Vec3;"),
            @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;getLocation()Lnet/minecraft/world/phys/Vec3;")
    }, require = 0)
    private Vec3 ringworld$localEndpoints(@Coerce Object owner, Operation<Vec3> original,
            @Share("first") LocalRef<Vec3> first,
            @Share("node") LocalRef<RingTrackSpace.Node> node) {
        return ringworld$pair(owner, original, first, node);
    }

    @WrapOperation(method = "/^lambda[$]updateExits[$][0-9]+$/", at = {
            @At(value = "INVOKE", target = "Lcom/zurrtum/create/content/trains/graph/TrackNodeLocation;getLocation()Lnet/minecraft/world/phys/Vec3;"),
            @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;getLocation()Lnet/minecraft/world/phys/Vec3;")
    }, require = 0)
    private static Vec3 ringworld$filterExit(@Coerce Object owner, Operation<Vec3> original,
            @Share("first") LocalRef<Vec3> first,
            @Share("node") LocalRef<RingTrackSpace.Node> node) {
        return ringworld$pair(owner, original, first, node);
    }

    @Unique
    private static Vec3 ringworld$pair(Object owner, Operation<Vec3> original, LocalRef<Vec3> first,
                                      LocalRef<RingTrackSpace.Node> node) {
        Vec3 point = original.call(owner);
        if (!(owner instanceof RingTrackSpace.Node current)) return point;
        if (first.get() == null) {
            first.set(point);
            node.set(current);
            return point;
        }
        Vec3 start = first.get();
        first.set(null);
        if (node.get().ringworld$dimension() != current.ringworld$dimension()) return point;
        return RingTrackSpace.endpoint(RingTrackSpace.geometry(current.ringworld$dimension()), start, point);
    }
}
