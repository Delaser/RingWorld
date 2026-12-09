package dev.ringworld.server;

import com.mojang.brigadier.arguments.ArgumentType;
import net.minecraft.commands.arguments.StringArgument;

final class RingCommandArguments {
    private RingCommandArguments() { }

    static ArgumentType<String> word() {
        return StringArgument.word();
    }
}
