package dev.ringworld.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RingClientCommandRoutingTest {
    @Test
    void ringlightsExecutesLocallyWhileServerBranchesUseForwardingSignal()
            throws Exception {
        CommandDispatcher<Object> dispatcher = dispatcher();

        assertEquals(1, dispatcher.execute("ringworld ringlights", new Object()));
        assertForwarded(dispatcher, "ringworld sky night");
        assertForwarded(dispatcher, "ringworld sun large");
        assertForwarded(dispatcher, "ringworld unknown child");
        assertForwarded(dispatcher, "ringworld");
    }

    @Test
    void distortionUpdatesOnlyThisSessionAndKeepsServerFallback() throws Exception {
        var commands = new CommandDispatcher<Object>();
        var messages = new java.util.ArrayList<String>();
        commands.register(RingClientCommandRouting.withServerFallback(
                RingClientCommandRouting.withDistortion(LiteralArgumentBuilder.<Object>literal("ringworld"),
                        (source, message) -> messages.add(message))));
        RingDistortionTuning.clearSession();
        try {
            var player = new Object();
            commands.execute("ringworld distortion", player);
            assertEquals(RingDistortionTuning.summary(), messages.get(0));
            commands.execute("ringworld distortion off", player);
            assertEquals(false, RingDistortionTuning.enabled());
            for (int value = 1; value <= 8; value++) {
                commands.execute("ringworld distortion distance " + value, player);
                assertEquals(value, RingDistortionTuning.chunks());
            }
            for (int invalid : new int[]{0, 9}) {
                assertThrows(CommandSyntaxException.class,
                        () -> commands.execute("ringworld distortion distance " + invalid, player));
            }
            assertEquals(8, RingDistortionTuning.chunks());
            commands.execute("ringworld distortion on", player);
            assertEquals(true, RingDistortionTuning.enabled());
            commands.execute("ringworld distortion show", player);
            assertEquals(RingDistortionTuning.summary(), messages.get(messages.size() - 1));
            assertForwarded(commands, "ringworld sky night");
        } finally {
            RingDistortionTuning.clearSession();
        }
        assertEquals(true, RingDistortionTuning.sessionCleared());
    }

    private static CommandDispatcher<Object> dispatcher() {
        CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
        var ringlights = LiteralArgumentBuilder.<Object>literal("ringlights")
                .executes(context -> 1);
        dispatcher.register(RingClientCommandRouting.withServerFallback(
                LiteralArgumentBuilder.<Object>literal("ringworld")
                        .then(ringlights)));
        return dispatcher;
    }

    private static void assertForwarded(
            CommandDispatcher<Object> dispatcher, String command) {
        CommandSyntaxException failure = assertThrows(
                CommandSyntaxException.class,
                () -> dispatcher.execute(command, new Object()));
        assertSame(CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownCommand(),
                failure.getType());
    }
}
