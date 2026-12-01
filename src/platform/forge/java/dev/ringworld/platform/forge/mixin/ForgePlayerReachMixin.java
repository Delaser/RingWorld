package dev.ringworld.platform.forge.mixin;

import dev.ringworld.server.RingInteractionReach;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.extensions.IForgePlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Both legacy Forge-family loaders delegate packet reach to their player extension. */
@Mixin(value = IForgePlayer.class, remap = false)
public interface ForgePlayerReachMixin {
    @ModifyVariable(method = "canReach(Lnet/minecraft/core/BlockPos;D)Z",
            at = @At("HEAD"), argsOnly = true)
    private BlockPos ringworld$nearestBlock(BlockPos pos) {
        return (Object) this instanceof ServerPlayer player ? RingInteractionReach.nearestBlock(player, pos) : pos;
    }

    // Forge 47.4.28 has this raw-attribute path. NeoForge 47.1.106 calls canReach directly.
    @ModifyVariable(method = "canReachRaw(Lnet/minecraft/core/BlockPos;D)Z",
            at = @At("HEAD"), argsOnly = true, require = 0)
    private BlockPos ringworld$nearestRawBlock(BlockPos pos) {
        return (Object) this instanceof ServerPlayer player ? RingInteractionReach.nearestBlock(player, pos) : pos;
    }

    @ModifyVariable(method = "isCloseEnough", at = @At("STORE"), ordinal = 0)
    private AABB ringworld$nearestEntityBox(AABB box) {
        return (Object) this instanceof ServerPlayer player ? RingInteractionReach.nearestBox(player, box) : box;
    }
}
