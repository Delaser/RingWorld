package dev.ringworld.client.mixin.compat;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ringworld.client.compat.SodiumMeshBridge;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager", remap = false)
abstract class SodiumBridgeManagerMixin {
    @Shadow @Final private ClientLevel level;
    @Shadow private long lastFrameAtTime;

    @WrapOperation(method = "onSectionAdded", at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/region/RenderRegion;addSection("
                    + "Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSection;)V"))
    private void ringworld$bindOwner(@Coerce Object region, @Coerce Object value, Operation<Void> add,
                                      int x, int y, int z) {
        add.call(region, value);
        ((SodiumMeshBridge.Section) value).ringworld$own(level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false));
    }

    // Use the ordinary path which installs initial section information, so
    // visibility, global block entities and the new section are registered together.
    @ModifyExpressionValue(method = "onSectionAdded", at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;hasOnlyAir()Z"),
            @At(value = "INVOKE", target = "Lnet/minecraft/class_2826;method_38292()Z")
    }, require = 1, allow = 1)
    private boolean ringworld$hasInitialMesh(boolean air, int x, int y, int z) {
        return air || SodiumMeshBridge.has(x, y, z);
    }

    @WrapOperation(method = "onSectionAdded", at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSectionManager;updateSectionInfo("
                    + "Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSection;"
                    + "Lnet/caffeinemc/mods/sodium/client/render/chunk/data/BuiltSectionInfo;)Z"))
    private boolean ringworld$install(@Coerce Object manager, @Coerce Object value, @Coerce Object empty,
                                  Operation<Boolean> update) {
        var section = (SodiumMeshBridge.Section) value;
        Object retained = SodiumMeshBridge.take(section);
        boolean result = update.call(manager, value, retained == null ? empty : retained);
        if (retained != null) section.ringworld$refreshMesh(lastFrameAtTime);
        return result;
    }
}
