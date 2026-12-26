package dev.ringworld.platform.neoforge.mixin;

import net.neoforged.fml.event.config.ModConfigEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** NeoForge can detach the server file before notifying listeners of its unload. */
@Pseudo
@Mixin(targets = "com.talhanation.smallships.neoforge.common.CommonModBus", remap = false)
abstract class SmallShipsConfigMixin {
    @Inject(method = "initRegisterConfigs(Lnet/neoforged/fml/event/config/ModConfigEvent;)V",
            at = @At(value = "INVOKE", ordinal = 0,
                    target = "Lnet/neoforged/fml/config/ModConfig;getFullPath()Ljava/nio/file/Path;"),
            cancellable = true, require = 0, allow = 1)
    private static void ringworld$skipDetachedFileRead(ModConfigEvent event, CallbackInfo callback) {
        if (event instanceof ModConfigEvent.Unloading && event.getConfig().getLoadedConfig() == null) {
            callback.cancel();
        }
    }
}
