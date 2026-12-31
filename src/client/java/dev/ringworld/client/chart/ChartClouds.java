package dev.ringworld.client.chart;

import dev.ringworld.client.ClientRingState;
import net.minecraft.client.Minecraft;

/** A change of chart must not advance the cloud texture by thousands of cells. */
public interface ChartClouds {
    long ringworld$cloudOriginX();

    default double ringworld$cloudX(double x) {
        return x - ringworld$cloudOriginX();
    }

    static double cameraX(double x) {
        var level = Minecraft.getInstance().level;
        if (ClientRingState.geometry(level) == null) return x;
        return ((ChartClouds) level).ringworld$cloudX(x);
    }
}
