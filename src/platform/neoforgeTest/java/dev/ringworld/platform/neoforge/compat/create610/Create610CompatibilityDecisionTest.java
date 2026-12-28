package dev.ringworld.platform.neoforge.compat.create610;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Create610CompatibilityDecisionTest {
    @Test
    void absentCreateSkipsSilentlyRegardlessOfOtherVersions() {
        var result = Create610CompatibilityDecision.evaluate(
                "unexpected", "unexpected", null, null);

        assertEquals(Create610CompatibilityDecision.State.CREATE_ABSENT, result.state());
        assertFalse(result.enabled());
        assertNull(result.observedTuple());
    }

    @Test
    void exactQualifiedTupleEnablesTheAdapter() {
        var result = Create610CompatibilityDecision.evaluate(
                "1.21.1", "21.1.239", "6.0.10", "1.0.6");

        assertEquals(Create610CompatibilityDecision.State.EXACT, result.state());
        assertTrue(result.enabled());
    }

    @Test
    void worldVisualsUseTheExactFlywheelAbiIndependentlyOfCreate() {
        assertTrue(Create610CompatibilityDecision.matchesFlywheel("1.21.1", "21.1.239", "1.0.6"));
        assertFalse(Create610CompatibilityDecision.matchesFlywheel("1.21.2", "21.1.239", "1.0.6"));
        assertFalse(Create610CompatibilityDecision.matchesFlywheel("1.21.1", "21.1.238", "1.0.6"));
        assertFalse(Create610CompatibilityDecision.matchesFlywheel("1.21.1", "21.1.239", "1.0.7"));
        assertFalse(Create610CompatibilityDecision.matchesFlywheel("1.21.1", "21.1.239", null));
        assertFalse(Create610CompatibilityDecision.evaluate("1.21.1", "21.1.239", null, "1.0.6").enabled());
    }

    @Test
    void newerLoaderStillRequiresExactModAbis() {
        assertTrue(Create610CompatibilityDecision.evaluate("1.21.1", "21.1.247", "6.0.10", "1.0.6").enabled());
        assertUnqualified("1.21.1", "21.1.268", "6.0.11", "1.0.6");
        assertUnqualified("1.21.1", "21.1.268", "6.0.10", "1.0.7");
        assertUnqualified("1.21.1", "21.1.247", "6.0.10", "1.0.7");
    }

    @Test
    void loaderMaintenanceUpdatesUseTheSamePreflight() {
        for (String loader : new String[] {"21.1.239", "21.1.246", "21.1.247", "21.1.268", "21.1.300"}) {
            assertTrue(Create610CompatibilityDecision.matchesFlywheel("1.21.1", loader, "1.0.6"), loader);
            assertTrue(Create610CompatibilityDecision.evaluate("1.21.1", loader, "6.0.10", "1.0.6").enabled(), loader);
        }
    }

    @Test
    void rejectsOtherLinesUnknownLoadersAndQualifiedBuilds() {
        for (String loader : new String[] {null, "", "21.1", "21.1.", "21.1.238", "21.2.268", "21.10.268",
                "21.1.0268", "21.1.+268", "21.1.268.1", "21.1.268-beta", "21.1.268 ", "21.1.2147483648"}) {
            assertFalse(Create610CompatibilityDecision.matchesFlywheel("1.21.1", loader, "1.0.6"), loader);
            assertUnqualified("1.21.1", loader, "6.0.10", "1.0.6");
        }
    }

    @Test
    void everyVersionBoundaryFailsClosed() {
        assertUnqualified("1.21.2", "21.1.239", "6.0.10", "1.0.6");
        assertUnqualified("1.21.1", "21.1.238", "6.0.10", "1.0.6");
        assertUnqualified("1.21.1", "21.1.239", "6.0.11", "1.0.6");
        assertUnqualified("1.21.1", "21.1.239", "6.0.10", "1.0.7");
        assertUnqualified("1.21.1", "21.1.239", "6.0.10", null);
    }

    private static void assertUnqualified(String minecraft, String neoForge,
                                          String create, String flywheel) {
        var result = Create610CompatibilityDecision.evaluate(
                minecraft, neoForge, create, flywheel);
        assertEquals(Create610CompatibilityDecision.State.UNQUALIFIED, result.state());
        assertFalse(result.enabled());
        assertTrue(result.observedTuple().contains("Minecraft=" + minecraft));
    }
}
