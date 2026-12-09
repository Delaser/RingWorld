package dev.ringworld.mixin.c2me;

import dev.ringworld.world.RingSourceNoiseRouter;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RandomState.class)
abstract class SeededNoiseRouterMixin implements RingSourceNoiseRouter {
    @Shadow @Final private NoiseRouter router;
    @Unique private NoiseRouter ringworld$seeded;

    // Capture vanilla's seeded graph before optional density compilers replace its nodes.
    @Inject(method = "<init>", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, ordinal = 0,
            target = "Lnet/minecraft/world/level/levelgen/RandomState;router:Lnet/minecraft/world/level/levelgen/NoiseRouter;",
            shift = At.Shift.AFTER))
    private void ringworld$rememberSeededRouter(CallbackInfo ci) {
        ringworld$seeded = router;
    }

    @Override public NoiseRouter ringworld$seededRouter() { return ringworld$seeded; }
}
