package dev.ringworld.platform;

import net.minecraftforge.fml.loading.LoadingModList;

/** Select the verified Flywheel shader-source and program ABI during Mixin discovery. */
public final class FlywheelVersion {
    private FlywheelVersion() { }

    public static boolean supportsTrains() {
        var mods = LoadingModList.get();
        return mods != null && mods.getMods().stream().anyMatch(mod ->
                mod.getModId().equals("create") && mod.getVersion().toString().equals("6.0.8"));
    }

    public static boolean supported() {
        var mods = LoadingModList.get();
        return mods != null && mods.getMods().stream().anyMatch(mod ->
                mod.getModId().equals("flywheel") && mod.getVersion().toString().equals("1.0.5"));
    }
}
