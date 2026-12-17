package dev.ringworld.client;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.function.BiConsumer;

/**
 * Adds a fail-through branch to a client-owned command root that is also
 * owned by the server. Both 1.21.1 loaders treat Brigadier's unknown-command
 * signal as permission to send the original command to the server.
 */
public final class RingClientCommandRouting {
    private static final String SERVER_FALLBACK_ARGUMENT = "ringworldServerCommand";

    private RingClientCommandRouting() { }

    public static <S> LiteralArgumentBuilder<S> withServerFallback(
            LiteralArgumentBuilder<S> root) {
        return root.executes(context -> forwardToServer())
                .then(RequiredArgumentBuilder.<S, String>argument(
                                SERVER_FALLBACK_ARGUMENT,
                                StringArgumentType.greedyString())
                        .executes(context -> forwardToServer()));
    }

    /** The command and the Display page always update the same client session. */
    public static <S> LiteralArgumentBuilder<S> withDistortion(
            LiteralArgumentBuilder<S> root, BiConsumer<S, String> feedback) {
        var distortion = LiteralArgumentBuilder.<S>literal("distortion");
        com.mojang.brigadier.Command<S> show = context -> {
            feedback.accept(context.getSource(), RingDistortionTuning.summary());
            return 1;
        };
        distortion.executes(show).then(LiteralArgumentBuilder.<S>literal("show").executes(show));
        for (boolean enabled : new boolean[]{true, false}) {
            distortion.then(LiteralArgumentBuilder.<S>literal(enabled ? "on" : "off").executes(context -> {
                feedback.accept(context.getSource(), RingDistortionTuning.select(enabled));
                return 1;
            }));
        }
        distortion.then(LiteralArgumentBuilder.<S>literal("distance")
                .then(RequiredArgumentBuilder.<S, Integer>argument("chunks", IntegerArgumentType.integer(1, 8))
                        .executes(context -> {
                            feedback.accept(context.getSource(), RingDistortionTuning.distance(
                                    IntegerArgumentType.getInteger(context, "chunks")));
                            return 1;
                        })));
        return root.then(distortion);
    }

    private static int forwardToServer() throws CommandSyntaxException {
        throw CommandSyntaxException.BUILT_IN_EXCEPTIONS
                .dispatcherUnknownCommand().create();
    }
}
