package dev.ringworld.client.compat;

/** The 26.3 package supports both the original GL shader linker and Iris's later stage map. */
public final class IrisProgramLayout {
    private static final String PHASE_UNIFORMS = "dev/ringworld/client/mixin/compat/IrisPhaseUniforms.class";
    private static final String WORLD_TARGETS = "net/irisshaders/iris/targets/WorldRenderTargets.class";

    private IrisProgramLayout() {}

    public static boolean mapped(ClassLoader loader) {
        return loader.getResource(WORLD_TARGETS) != null;
    }

    static boolean accepts(ClassLoader loader, String mixin) {
        if (loader.getResource(PHASE_UNIFORMS) == null) return true;
        return switch (mixin.substring(mixin.lastIndexOf('.') + 1)) {
            case "IrisPhaseProjection", "IrisPhaseUniforms" -> mapped(loader);
            case "IrisPackTargetAccess", "IrisPackProjectionUniforms", "IrisPackTerrainProjection" -> !mapped(loader);
            default -> true;
        };
    }
}
