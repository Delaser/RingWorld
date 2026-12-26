package dev.ringworld.platform.neoforge.compat.create610;

import java.util.Objects;

/** Select the known mod interfaces on stable patches of the same game and loader line. */
public final class Create610CompatibilityDecision {
    public static final String MINECRAFT_VERSION = "1.21.1";
    private static final String LOADER_PREFIX = "21.1.";
    private static final int FIRST_LOADER_PATCH = 239;
    public static final String CREATE_VERSION = "6.0.10";
    public static final String FLYWHEEL_VERSION = "1.0.6";

    private Create610CompatibilityDecision() { }

    // Loader patch numbers are not a proxy for the Create ABI. Keep the
    // tested floor and reject snapshots, qualifiers and other game lines.
    private static boolean supportsLoader(String value) {
        if (value == null || !value.startsWith(LOADER_PREFIX)) return false;
        try {
            int patch = Integer.parseInt(value, LOADER_PREFIX.length(), value.length(), 10);
            return patch >= FIRST_LOADER_PATCH && value.equals(LOADER_PREFIX + patch);
        } catch (NumberFormatException malformed) {
            return false;
        }
    }

    public static boolean matchesFlywheel(String minecraft, String neoForge, String flywheel) {
        return MINECRAFT_VERSION.equals(minecraft) && supportsLoader(neoForge)
                && FLYWHEEL_VERSION.equals(flywheel);
    }

    public static Result evaluate(String minecraftVersion, String neoForgeVersion,
                                  String createVersion, String flywheelVersion) {
        if (createVersion == null) return new Result(State.CREATE_ABSENT, null);
        boolean exact = matchesFlywheel(minecraftVersion, neoForgeVersion, flywheelVersion)
                && Objects.equals(CREATE_VERSION, createVersion);
        if (exact) return new Result(State.EXACT, null);
        return new Result(State.UNQUALIFIED, "Minecraft=" + shown(minecraftVersion)
                + ", NeoForge=" + shown(neoForgeVersion)
                + ", Create=" + shown(createVersion)
                + ", Flywheel=" + shown(flywheelVersion));
    }

    private static String shown(String value) {
        return value == null ? "absent" : value;
    }

    public enum State {
        CREATE_ABSENT,
        UNQUALIFIED,
        EXACT
    }

    public record Result(State state, String observedTuple) {
        public boolean enabled() {
            return state == State.EXACT;
        }
    }
}
