package dev.ringworld.client.render;

import dev.ringworld.client.ClientRingState;
import dev.ringworld.world.RingDimensionReport;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;

/** Exact inverse of 1.20.1's cloud mesh scale/translation for the curved-cloud shader. */
public final class RingCloudShaderState {
    private static ShaderInstance shader;
    public static void installShader(ShaderInstance loaded) { shader = loaded; }
    public static ShaderInstance shader() { return shader; }

    private static float cellX;
    private static float cellY;
    private static float cellZ;

    private RingCloudShaderState() { }

    public static void update(float cloudTicks, double cameraX,
                              double cameraY, double cameraZ) {
        Minecraft client = Minecraft.getInstance();
        if (ClientRingState.geometry() == null || client.level == null) {
            cellX = cellY = cellZ = 0.0F;
            return;
        }
        updateOffsets(cloudTicks, cameraX, cameraY, cameraZ, cloudBaseY());
    }

    // Match LevelRenderer's float operations before widening. Even a small
    // rounding difference can put the inverse on the other side of a cell.
    static void updateOffsets(float cloudTicks, double cameraX, double cameraY,
                              double cameraZ, float cloudHeight) {
        double drift = cloudTicks * 0.03F;
        double x = (cameraX + drift) / 12.0;
        double y = cloudHeight - (float)cameraY + 0.33F;
        double z = cameraZ / 12.0 + 0.33F;
        x -= Math.floor(x / 2048.0) * 2048.0;
        z -= Math.floor(z / 2048.0) * 2048.0;
        cellX = (float)(x - Math.floor(x));
        cellY = (float)(y / 4.0 - Math.floor(y / 4.0)) * 4.0F;
        cellZ = (float)(z - Math.floor(z));
    }

    public static float cloudBaseY() {
        Minecraft client = Minecraft.getInstance();
        int bottom = client.level == null
                ? RingDimensionReport.VANILLA_OVERWORLD_BOTTOM_Y
                : client.level.getMinBuildHeight();
        return dev.ringworld.world.RingCloudBounds.baseHeight(bottom, ClientRingState.wallHeightBlocks());
    }

    public static float cellX() { return cellX; }
    public static float cellY() { return cellY; }
    public static float cellZ() { return cellZ; }
}
