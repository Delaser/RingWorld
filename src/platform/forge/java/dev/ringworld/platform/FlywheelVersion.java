package dev.ringworld.platform;

import net.minecraftforge.fml.loading.LoadingModList;

/** Select the verified Flywheel shader-source and program ABI during Mixin discovery. */
public final class FlywheelVersion {
    private FlywheelVersion() { }

    public static boolean supported() {
        var mods = LoadingModList.get();
        return mods != null && mods.getMods().stream().anyMatch(mod ->
                mod.getModId().equals("flywheel") && mod.getVersion().toString().equals("1.0.5"));
    }
}
