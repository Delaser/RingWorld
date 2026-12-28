package dev.ringworld.compat.create608.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingCameraSpace;
import net.minecraft.server.level.ServerPlayer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Compare validated remote motion and both previous good samples beside the controlled entity. */
@Pseudo
@Mixin(targets = "com.railwayteam.railways.util.packet.CameraMovePacket", remap = false)
abstract class RailCameraMoveMixin {
    @ModifyExpressionValue(method = {"handle(Lnet/minecraft/server/level/ServerPlayer;)V", "handle(Lnet/minecraft/class_3222;)V"}, at = {
            @At(value = "INVOKE", ordinal = 0,
                    target = "Lcom/railwayteam/railways/util/packet/CameraMovePacket;clampHorizontal(D)D"),
            @At(value = "FIELD", opcode = Opcodes.GETFIELD,
                    target = "Lcom/railwayteam/railways/content/conductor/ConductorEntity;firstGoodX:D"),
            @At(value = "FIELD", opcode = Opcodes.GETFIELD,
                    target = "Lcom/railwayteam/railways/content/conductor/ConductorEntity;lastGoodX:D")
    }, require = 3, allow = 3)
    private double ringworld$cameraX(double value, @Local(argsOnly = true) ServerPlayer sender) {
        var eye = sender.getCamera();
        var world = sender.serverLevel();
        if (eye == null || eye == sender || eye.level() != world || !RingWorldServer.periodic(world)) return value;
        return RingCameraSpace.x(RingWorldServer.geometryFor(world), value, eye.getX());
    }

    @ModifyExpressionValue(method = {"handle(Lnet/minecraft/server/level/ServerPlayer;)V", "handle(Lnet/minecraft/class_3222;)V"}, at = {
            @At(value = "INVOKE", ordinal = 1,
                    target = "Lcom/railwayteam/railways/util/packet/CameraMovePacket;clampHorizontal(D)D"),
            @At(value = "FIELD", opcode = Opcodes.GETFIELD,
                    target = "Lcom/railwayteam/railways/content/conductor/ConductorEntity;firstGoodZ:D"),
            @At(value = "FIELD", opcode = Opcodes.GETFIELD,
                    target = "Lcom/railwayteam/railways/content/conductor/ConductorEntity;lastGoodZ:D")
    }, require = 3, allow = 3)
    private double ringworld$cameraZ(double value, @Local(argsOnly = true) ServerPlayer sender) {
        var eye = sender.getCamera();
        var world = sender.serverLevel();
        if (eye == null || eye == sender || eye.level() != world || !RingWorldServer.periodic(world)) return value;
        return RingCameraSpace.z(RingWorldServer.geometryFor(world), value, eye.getZ());
    }
}
