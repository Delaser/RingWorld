package dev.ringworld.mixin.rail;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.ringworld.world.RingTrackSpace;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Keep Create's collision segments short before its range and intersection checks. */
@Pseudo
@Mixin(targets = {
        "com.zurrtum.create.content.trains.entity.Train",
        "com.simibubi.create.content.trains.entity.Train"
}, remap = false)
abstract class RailCollisionMixin {
    @Unique private static final String RINGWORLD_COLLISION = "findCollidingTrain(Lnet/minecraft/world/level/Level;"
            + "Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/resources/ResourceKey;)";
    @Unique private static final String RINGWORLD_FLY = RINGWORLD_COLLISION + "Lcom/zurrtum/create/catnip/data/Pair;";
    @Unique private static final String RINGWORLD_CREATE = RINGWORLD_COLLISION + "Lnet/createmod/catnip/data/Pair;";

    @ModifyVariable(method = {RINGWORLD_FLY, RINGWORLD_CREATE}, at = @At("HEAD"),
            argsOnly = true, ordinal = 1, require = 1, allow = 1)
    private Vec3 ringworld$collisionEnd(Vec3 end, @Local(argsOnly = true, ordinal = 0) Vec3 start,
                                       @Local(argsOnly = true) ResourceKey<Level> key) {
        return RingTrackSpace.endpoint(RingTrackSpace.geometry(key), start, end);
    }

    // Create checks both contacts' dimension before sampling them. Keep the second
    // beside the first even if the peer straddles the antipode of the query.
    @ModifyExpressionValue(method = {RINGWORLD_FLY, RINGWORLD_CREATE}, at = {
            @At(value = "INVOKE", target = "Lcom/zurrtum/create/content/trains/entity/TravellingPoint;getPosition(Lcom/zurrtum/create/content/trains/graph/TrackGraph;)Lnet/minecraft/world/phys/Vec3;"),
            @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/entity/TravellingPoint;getPosition(Lcom/simibubi/create/content/trains/graph/TrackGraph;)Lnet/minecraft/world/phys/Vec3;")
    }, require = 2, allow = 2)
    private Vec3 ringworld$collisionContact(Vec3 position, @Local(argsOnly = true, ordinal = 0) Vec3 start,
                                           @Local(argsOnly = true) ResourceKey<Level> key,
                                           @Share("ringworld$peer") LocalRef<Vec3> peer) {
        Vec3 first = peer.get();
        Vec3 local = RingTrackSpace.endpoint(RingTrackSpace.geometry(key), first == null ? start : first, position);
        peer.set(first == null ? local : null);
        return local;
    }
}
