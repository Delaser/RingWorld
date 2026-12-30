package dev.ringworld.world;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RingLodCommandSuggestionsTest {
    @Test void sharedServerRootRetainsCommandsAndAcceptsEveryClientQuality() throws Exception {
        var dispatcher = new CommandDispatcher<Object>();
        var serverRoot = dispatcher.register(LiteralArgumentBuilder.<Object>literal("ringworld")
                .then(LiteralArgumentBuilder.<Object>literal("status").executes(context -> 17)));
        RingLodCommandSuggestions.ensurePresent(dispatcher);
        RingLodCommandSuggestions.ensurePresent(dispatcher);
        assertSame(serverRoot, dispatcher.getRoot().getChild("ringworld"));
        assertEquals(17, dispatcher.execute("ringworld status", new Object()));
        for (var quality : RingLodQuality.values()) {
            var parsed = dispatcher.parse("ringworld lod " + quality.command(), new Object());
            assertFalse(parsed.getReader().canRead());
            assertNotNull(parsed.getContext().getCommand());
        }
        assertEquals(0, dispatcher.execute("ringworld lod band 1.25", new Object()));
        assertEquals(0, dispatcher.execute("ringworld shadersupport off", new Object()));
        assertEquals(0, dispatcher.execute("ringworld atlascontrast 75", new Object()));
        var choices = dispatcher.getCompletionSuggestions(
                dispatcher.parse("ringworld lod ", new Object())).get();
        assertEquals(java.util.Set.of("low", "medium", "high", "ultra", "show", "reset", "band"),
                choices.getList().stream().map(s -> s.getText()).collect(java.util.stream.Collectors.toSet()));
        var suggestions = dispatcher.getCompletionSuggestions(
                dispatcher.parse("ringworld ", new Object())).get();
        assertTrue(suggestions.getList().stream().anyMatch(s -> s.getText().equals("lod")));
    }

    @Test void freshCommandTreeGetsSuggestionsAfterReconnectOrServerRefresh() {
        var dispatcher = new CommandDispatcher<Object>();
        RingLodCommandSuggestions.ensurePresent(dispatcher);
        assertNotNull(dispatcher.getRoot().getChild("ringworld").getChild("lod").getChild("show"));
        assertNotNull(dispatcher.getRoot().getChild("ringworld").getChild("lod").getChild("reset"));
    }
}
