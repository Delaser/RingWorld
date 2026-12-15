package dev.ringworld.platform.forge.mixin;

import dev.ringworld.platform.forge.ForgePeriodicReach;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;

/** Player implements IForgePlayer directly. Add its more specific periodic defaults. */
@Mixin(Player.class)
abstract class ForgePlayerReachMixin implements ForgePeriodicReach {}
