package dev.ringworld.mixin.rail;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTrackSpace;
import java.util.Map;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/** Resolve the wheelbase in the dimension of this particular pair of anchors. */
@Pseudo
@Mixin(targets = {
        "com.zurrtum.create.content.trains.entity.Carriage",
        "com.simibubi.create.content.trains.entity.Carriage"
}, remap = false)
abstract class RailCarriageMixin {
    @Shadow @Final private Map<ResourceKey<Level>, ?> entities;

    @WrapOperation(method = "getAnchorDiff()D", at = {
            @At(value = "INVOKE", target = "Lcom/zurrtum/create/content/trains/entity/Carriage$DimensionalCarriageEntity;leadingAnchor()Lnet/minecraft/world/phys/Vec3;"),
            @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/entity/Carriage$DimensionalCarriageEntity;leadingAnchor()Lnet/minecraft/world/phys/Vec3;")
    }, require = 0)
    private Vec3 ringworld$anchorOwner(@Coerce Object owner, Operation<Vec3> original,
            @Share("ringworld$geometry") LocalRef<RingGeometry> geometry) {
        geometry.set(owner == entities.get(Level.OVERWORLD) ? RingTrackSpace.geometry(Level.OVERWORLD)
                : owner == entities.get(Level.NETHER) ? RingTrackSpace.geometry(Level.NETHER) : null);
        return original.call(owner);
    }

    @WrapOperation(method = "getAnchorDiff()D", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;distanceTo(Lnet/minecraft/world/phys/Vec3;)D"), require = 0)
    private double ringworld$wheelbase(Vec3 lead, Vec3 trailing, Operation<Double> distance,
            @Share("ringworld$geometry") LocalRef<RingGeometry> geometry) {
        return distance.call(lead, RingTrackSpace.endpoint(geometry.get(), lead, trailing));
    }
}
