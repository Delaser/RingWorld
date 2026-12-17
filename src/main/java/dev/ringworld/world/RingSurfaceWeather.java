package dev.ringworld.world;

/** Weather tone for terrain; precipitation must never erase the ring surface. */
public final class RingSurfaceWeather {
    public static final float FULL_RAIN_REVEAL = 0.65F;

    private RingSurfaceWeather() { }

    public static float rain(float rainLevel) {
        return Float.isFinite(rainLevel)
                ? Math.max(0.0F, Math.min(1.0F, rainLevel)) : 1.0F;
    }

    /** Far-field reveal before terrain haze. Near geometry keeps its normal weather lighting. */
    public static float reveal(float rainLevel) {
        return 1.0F - rain(rainLevel) * (1.0F - FULL_RAIN_REVEAL);
    }
}
