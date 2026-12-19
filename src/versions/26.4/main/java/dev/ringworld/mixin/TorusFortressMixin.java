package dev.ringworld.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.server.RingNether;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkGenerator.class)
abstract class TorusFortressMixin {
    @Inject(method = "createStructures", at = @At("HEAD"))
    private void ringworld$reserveFortress(CallbackInfoReturnable<?> ci,
            @Local(argsOnly = true) ChunkGeneratorStructureState state,
            @Local(argsOnly = true) StructureManager manager,
            @Local(argsOnly = true) ChunkAccess chunk) {
        RingNether.installFortress(state, manager, chunk);
    }
}
