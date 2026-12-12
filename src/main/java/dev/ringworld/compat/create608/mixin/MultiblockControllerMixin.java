package dev.ringworld.compat.create608.mixin;

import dev.ringworld.compat.create608.RingCreate608ClientLevelIdentity;
import dev.ringworld.compat.create608.RingCreate608ServerCoordinates;
import dev.ringworld.world.RingBlockCoordinates;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Belt, tank and vault controllers use the same storage and presentation contract on both loaders. */
@Pseudo
@Mixin(targets = {"com.simibubi.create.content.kinetics.belt.BeltBlockEntity",
        "com.simibubi.create.content.fluids.tank.FluidTankBlockEntity",
        "com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity"}, remap = false)
abstract class MultiblockControllerMixin {
    @Shadow(remap = false) protected BlockPos controller;
    @Unique private boolean ringworld$waitingForLevel;

    @ModifyVariable(method = "setController", at = @At("HEAD"), argsOnly = true, require = 1)
    private BlockPos ringworld$setController(BlockPos position) {
        return ringworld$controllerImage(position, false);
    }

    @Inject(method = "read(Lnet/minecraft/nbt/CompoundTag;Z)V", at = @At("RETURN"), require = 1)
    private void ringworld$read(CompoundTag tag, boolean clientPacket, CallbackInfo ci) {
        controller = ringworld$controllerImage(controller, clientPacket);
    }

    @Inject(method = "tick()V", at = @At("HEAD"), require = 1)
    private void ringworld$attached(CallbackInfo ci) {
        if (ringworld$waitingForLevel) controller = ringworld$controllerImage(controller, true);
    }

    @Unique
    private BlockPos ringworld$controllerImage(BlockPos position, boolean clientPacket) {
        ringworld$waitingForLevel = false;
        if (position == null) return null;
        BlockEntity owner = (BlockEntity)(Object)this;
        Level level = owner.getLevel();
        if (level != null && level.dimension() != Level.OVERWORLD) return position;
        if (clientPacket || level != null && level.isClientSide) {
            var ring = RingCreate608ClientLevelIdentity.geometry();
            if (ring != null && RingCreate608ClientLevelIdentity.owns(level))
                return RingBlockCoordinates.nearestImageBlockPos(position, owner.getBlockPos().getX(), ring);
            ringworld$waitingForLevel = clientPacket && (level == null || ring == null);
            return position;
        }
        return RingCreate608ServerCoordinates.canonicalController(owner, position);
    }

    // Tanks and vaults also serialize LastKnownPos. Never translate unrelated position tags.
    @ModifyArg(method = "write(Lnet/minecraft/nbt/CompoundTag;Z)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/nbt/NbtUtils;writeBlockPos(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/nbt/CompoundTag;"),
            index = 0, require = 1, allow = 2)
    private BlockPos ringworld$storedController(BlockPos value) {
        if (value != controller || value == null) return value;
        BlockEntity owner = (BlockEntity)(Object)this;
        Level level = owner.getLevel();
        if (level != null && level.isClientSide) {
            var ring = RingCreate608ClientLevelIdentity.geometry();
            return ring != null && level.dimension() == Level.OVERWORLD && RingCreate608ClientLevelIdentity.owns(level)
                    ? RingBlockCoordinates.canonicalBlockPos(value, ring) : value;
        }
        return RingCreate608ServerCoordinates.canonicalController(owner, value);
    }
}
