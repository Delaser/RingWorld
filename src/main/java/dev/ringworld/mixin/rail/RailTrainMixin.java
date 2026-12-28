package dev.ringworld.mixin.rail;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.ringworld.world.RingTrackSpace;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Use the exact dimension requested for this coupling, including on a train occupying two worlds. */
@Pseudo
@Mixin(targets = {
        "com.zurrtum.create.content.trains.entity.Train",
        "com.simibubi.create.content.trains.entity.Train"
}, remap = false)
abstract class RailTrainMixin {
    @ModifyArg(method = "tick", at = @At(value = "INVOKE",
            target = "Lcom/zurrtum/create/content/trains/entity/Carriage;getDimensionalIfPresent(Lnet/minecraft/resources/ResourceKey;)Lcom/zurrtum/create/content/trains/entity/Carriage$DimensionalCarriageEntity;"),
            index = 0, require = 0)
    private ResourceKey<Level> ringworld$flyCouplingDimension(ResourceKey<Level> dimension,
            @Share("ringworld$space") LocalRef<ResourceKey<Level>> space) {
        space.set(dimension);
        return dimension;
    }

    @ModifyArg(method = "tick", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/trains/entity/Carriage;getDimensionalIfPresent(Lnet/minecraft/resources/ResourceKey;)Lcom/simibubi/create/content/trains/entity/Carriage$DimensionalCarriageEntity;"),
            index = 0, require = 0)
    private ResourceKey<Level> ringworld$createCouplingDimension(ResourceKey<Level> dimension,
            @Share("ringworld$space") LocalRef<ResourceKey<Level>> space) {
        space.set(dimension);
        return dimension;
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;distanceToSqr(Lnet/minecraft/world/phys/Vec3;)D"), require = 0)
    private double ringworld$spacing(Vec3 lead, Vec3 trailing, Operation<Double> distance,
            @Share("ringworld$space") LocalRef<ResourceKey<Level>> space) {
        return distance.call(lead, RingTrackSpace.endpoint(RingTrackSpace.geometry(space.get()), lead, trailing));
    }
}
