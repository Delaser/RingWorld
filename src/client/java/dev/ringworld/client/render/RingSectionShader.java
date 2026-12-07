package dev.ringworld.client.render;

/** Identifies the shader apply that uploads intrinsic chunk-section vertices. */
public interface RingSectionShader {
    boolean ringworld$setApplyingSection(boolean applying);
}
