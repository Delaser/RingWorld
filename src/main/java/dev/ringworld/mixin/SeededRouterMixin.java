package dev.ringworld.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ringworld.world.RingSeededRouter;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Capture the seeded tree without replacing the router installed by the generator. */
@Mixin(RandomState.class)
abstract class SeededRouterMixin implements RingSeededRouter {
    @Unique private NoiseRouter ringworld$seeded;

    @ModifyExpressionValue(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/NoiseRouter;mapAll(Lnet/minecraft/world/level/levelgen/DensityFunction$Visitor;)Lnet/minecraft/world/level/levelgen/NoiseRouter;"))
    private NoiseRouter ringworld$rememberSeededGraph(NoiseRouter router) {
        ringworld$seeded = router;
        return router;
    }

    @Override public NoiseRouter ringworld$seededRouter() { return ringworld$seeded; }
}
