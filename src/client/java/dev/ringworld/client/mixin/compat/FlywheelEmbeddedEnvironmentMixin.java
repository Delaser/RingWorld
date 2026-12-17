package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.FlywheelEntityEmbeddings;
import dev.ringworld.client.compat.FlywheelProjectionFrame;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.engine_room.flywheel.backend.engine.embed.EmbeddedEnvironment", remap = false)
abstract class FlywheelEmbeddedEnvironmentMixin implements FlywheelEntityEmbeddings.Owned {
    @Unique private Entity ringworld$owner;
    @Unique private float ringworld$x, ringworld$encodedY, ringworld$z;

    @Override public void ringworld$setOwner(Entity owner) { ringworld$owner = owner; }

    @Inject(method = "createEmbedding", at = @At("RETURN"))
    private void ringworld$inheritOwner(CallbackInfoReturnable<?> ci) {
        if (ringworld$owner != null && ci.getReturnValue() instanceof FlywheelEntityEmbeddings.Owned child) {
            child.ringworld$setOwner(ringworld$owner);
        }
    }

    @Inject(method = "flush", at = @At("RETURN"))
    private void ringworld$writePivot(long address, CallbackInfo ci) {
        Vec3 pivot = FlywheelProjectionFrame.pivot(ringworld$owner);
        if (pivot == null) {
            ringworld$encodedY = 0;
            return;
        }
        ringworld$x = (float)pivot.x;
        // Zero marks an ordinary embedding. Keep a pivot at camera height distinguishable.
        ringworld$encodedY = (float)(pivot.y + Math.copySign(1.0, pivot.y));
        ringworld$z = (float)pivot.z;
        // Flywheel 1.0.5 writes a 64-byte pose and three padded columns for its mat3.
        // Its writer clears these three padding words on every flush, including arena reuse.
        MemoryUtil.memPutFloat(address + 76, ringworld$x);
        MemoryUtil.memPutFloat(address + 92, ringworld$encodedY);
        MemoryUtil.memPutFloat(address + 108, ringworld$z);
    }

    @Inject(method = "setupDraw", at = @At("RETURN"))
    private void ringworld$bindPivot(@Coerce Object program, CallbackInfo ci) {
        ((FlywheelEntityEmbeddings.Program)program).setVec3("RingWorldEntityPivot",
                ringworld$x, ringworld$encodedY, ringworld$z);
    }
}
