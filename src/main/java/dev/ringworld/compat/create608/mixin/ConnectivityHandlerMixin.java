package dev.ringworld.compat.create608.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.compat.create608.RingCreate608ServerCoordinates;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Y and Z multiblocks compare controller X against the origin and width. X builds compare Y and Z. */
@Pseudo
@Mixin(targets = "com.simibubi.create.api.connectivity.ConnectivityHandler", remap = false)
abstract class ConnectivityHandlerMixin {
    @WrapOperation(
            method = "tryToFormNewMultiOfWidth(Lnet/minecraft/world/level/block/entity/BlockEntity;"
                    + "ILcom/simibubi/create/api/connectivity/ConnectivityHandler$SearchCache;Z)I",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/entity/BlockEntity;getBlockPos()"
                            + "Lnet/minecraft/core/BlockPos;",
                    ordinal = 1),
            require = 1, allow = 1)
    private static BlockPos ringworld$nearestControllerForBounds(
            BlockEntity controller, Operation<BlockPos> original,
            @Local(index = 8) BlockPos origin,
            @Local(index = 11) Direction.Axis axis) {
        BlockPos controllerPosition = original.call(controller);
        if (axis == Direction.Axis.X || controller.getLevel() == null) {
            return controllerPosition;
        }
        return RingCreate608ServerCoordinates.nearestRelationshipPosition(
                controller.getLevel(), controllerPosition, origin.getX());
    }
}
