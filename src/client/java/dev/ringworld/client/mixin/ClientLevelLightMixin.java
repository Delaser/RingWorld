package dev.ringworld.client.mixin;

import dev.ringworld.client.chunk.RingPendingChunkLight;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
abstract class ClientLevelLightMixin implements RingPendingChunkLight.Owner {
    @Unique private final RingPendingChunkLight ringworld$light = new RingPendingChunkLight();

    @Override public RingPendingChunkLight ringworld$pendingLight() {
        return ringworld$light;
    }

    @Inject(method = "setServerVerifiedBlockState", at = @At("HEAD"))
    private void ringworld$lightBeforeEdit(BlockPos pos, BlockState state, int flags, CallbackInfo ci) {
        ringworld$light.beforeEdit(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
    }
}
