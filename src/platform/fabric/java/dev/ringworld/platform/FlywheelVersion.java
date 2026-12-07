package dev.ringworld.platform;

import net.fabricmc.loader.api.FabricLoader;

/** Select the verified Flywheel shader-source and program ABI during Mixin discovery. */
public final class FlywheelVersion {
    private FlywheelVersion() { }

    public static boolean supported() {
        return FabricLoader.getInstance().getModContainer("flywheel").map(mod ->
                mod.getMetadata().getVersion().getFriendlyString().equals("1.0.5+1.20.1.build.264")).orElse(false);
    }
}
