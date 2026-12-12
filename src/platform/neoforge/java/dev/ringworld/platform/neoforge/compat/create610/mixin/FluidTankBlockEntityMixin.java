package dev.ringworld.platform.neoforge.compat.create610.mixin;

import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TankAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

/** Expose the native tank inventory separately from shared multiblock ownership. */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.fluids.tank.FluidTankBlockEntity", remap = false)
abstract class FluidTankBlockEntityMixin implements RingCreate610TankAccess {
    @Shadow public abstract FluidTank getTankInventory();

    @Override
    public IFluidHandler ringworld$tankInventory() {
        return getTankInventory();
    }
}
