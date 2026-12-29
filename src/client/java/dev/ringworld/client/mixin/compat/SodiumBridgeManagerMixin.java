package dev.ringworld.client.mixin.compat;

import java.lang.invoke.MethodHandles;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ringworld.client.compat.SodiumMeshBridge;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.ChunkStatus;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager", remap = false)
abstract class SodiumBridgeManagerMixin {
    @Shadow @Final private ClientLevel world;

    @WrapOperation(method = "onSectionAdded", at = @At(value = "INVOKE",
            target = "Lme/jellysquid/mods/sodium/client/render/chunk/region/RenderRegion;addSection("
                    + "Lme/jellysquid/mods/sodium/client/render/chunk/RenderSection;)V"))
    private void ringworld$bindOwner(@Coerce Object region, @Coerce Object value, Operation<Void> add,
                                      int x, int y, int z) {
        add.call(region, value);
        ((SodiumMeshBridge.Section) value).ringworld$own(world.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false));
        // The native non-air branch still schedules INITIAL_BUILD and sort work.
        SodiumMeshBridge.restore(MethodHandles.lookup(), this, (SodiumMeshBridge.Section) value);
    }
}
