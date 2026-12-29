package dev.ringworld.compat.create608.mixin;

import dev.ringworld.world.RingCameraSpace;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.railwayteam.railways.content.conductor.ConductorEntity", remap = false)
abstract class RailCameraWindowMixin implements RingCameraSpace.Secondary {}
