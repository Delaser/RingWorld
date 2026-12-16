package dev.ringworld.client.compat;

import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.RingClientLodTuning;
import dev.ringworld.client.RingDistortionTuning;
import dev.ringworld.client.render.RingSurfaceTextureRenderer;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL20;

/** Locations belong to one linked Sodium or Iris program and expire with its shader interface. */
public final class LegacyTerrainUniforms {
    private int program = -1;
    private int layout, vertical, distortion, cameraY, handoff, detail, atmosphere, reveal, generationFog, drawn;

    public void bind(boolean enabled) {
        int current = GL20.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        if (current == 0) return;
        if (current != program) {
            program = current;
            layout = location("RingWorldLayout");
            vertical = location("RingWorldVertical");
            distortion = location("RingWorldDistortion");
            cameraY = location("RingWorldCameraY");
            handoff = location("RingWorldHandoff");
            detail = location("RingWorldDetail");
            atmosphere = location("RingWorldAtmosphere");
            reveal = location("RingWorldLegacyProxyRevealScale");
            generationFog = location("RingWorldLegacyGenerationFog");
            drawn = location("RingWorldLegacyProxyDrawn");
        }
        if (layout < 0) return;
        var client = Minecraft.getInstance();
        var geometry = enabled ? ClientRingState.terrainGeometry() : null;
        if (geometry == null) {
            GL20.glUniform4i(layout, 0, 0, 0, 0);
            return;
        }
        if (geometry.toroidal()) {
            var eye = client.gameRenderer.getMainCamera().getPosition();
            GL20.glUniform4i(layout, 2, geometry.circumferenceBlocks(), geometry.widthBlocks(), 0);
            GL20.glUniform4f(vertical, 0, 0, (float)eye.z, 0);
            GL20.glUniform1f(cameraY, (float)eye.y);
            GL20.glUniform1f(drawn, 0);
            return;
        }
        GL20.glUniform4i(layout, 1, geometry.circumferenceBlocks(), geometry.widthBlocks(), ClientRingState.wallHeightBlocks());
        var eye = client.gameRenderer.getMainCamera().getPosition();
        var correction = RingDistortionTuning.projection(geometry, eye);
        GL20.glUniform4f(vertical, ClientRingState.surfaceReferenceY(), 0, 0, (float)geometry.physicalCenterY());
        GL20.glUniform1f(cameraY, (float)eye.y);
        GL20.glUniform4f(distortion, RingDistortionTuning.enabled() ? 1f : 0f, (float)correction.coreBlocks(),
                (float)correction.blendEnd(), (float)correction.referenceRadius());
        if (handoff < 0) return;
        var profile = RingClientLodTuning.profile(geometry, client.options.getEffectiveRenderDistance() * 16.0);
        GL20.glUniform4f(handoff, (float)profile.liveFadeStartBlocks(), (float)profile.liveFadeEndBlocks(),
                (float)profile.proxyFadeStartBlocks(), (float)profile.proxyFadeEndBlocks());
        GL20.glUniform4f(detail, (float)profile.detailStartBlocks(), (float)profile.detailEndBlocks(), 1f, (float)profile.revealFar());
        GL20.glUniform4f(atmosphere, (float)profile.hazeNear(), (float)profile.hazeFar(), (float)profile.hazeExponent(), 0);
        GL20.glUniform1f(reveal, RingSurfaceTextureRenderer.legacyProxyRevealScale());
        GL20.glUniform1f(generationFog, RingSurfaceTextureRenderer.legacyProxyGenerationFog());
        GL20.glUniform1f(drawn, RingSurfaceTextureRenderer.legacyProxyDrawnThisFrame());
    }

    private int location(String name) { return GL20.glGetUniformLocation(program, name); }
}
