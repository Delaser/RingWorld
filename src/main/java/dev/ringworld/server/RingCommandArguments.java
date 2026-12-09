package dev.ringworld.server;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;

final class RingCommandArguments {
    private RingCommandArguments() { }

    static ArgumentType<String> word() {
        return StringArgumentType.word();
    }
}
