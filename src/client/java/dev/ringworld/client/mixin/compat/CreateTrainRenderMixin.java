package dev.ringworld.client.mixin.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/** The plugin binds the paired locals without linking optional Create types at startup. */
@Pseudo
@Mixin(targets = {
        "com.simibubi.create.content.trains.entity.CarriageBogey",
        "com.simibubi.create.content.trains.entity.CarriageCouplingRenderer"
}, remap = false)
abstract class CreateTrainRenderMixin { }
