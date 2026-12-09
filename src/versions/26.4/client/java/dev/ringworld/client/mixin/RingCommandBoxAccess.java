package dev.ringworld.client.mixin;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(CommandBox.class)
public interface RingCommandBoxAccess {
    @Accessor("dispatcher")
    CommandDispatcher<?> ringworld$dispatcher();
}
