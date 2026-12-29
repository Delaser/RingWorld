package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.SodiumMeshBridge;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.RenderSection", remap = false)
abstract class SodiumBridgeSectionMixin implements SodiumMeshBridge.Section {
    @Shadow public abstract boolean isBuilt();

    @Unique private Object ringworld$info;
    @Unique private LevelChunk ringworld$chunk;

    @Override public void ringworld$own(LevelChunk owner) { ringworld$chunk = owner; }
    @Override public LevelChunk ringworld$owner() { return ringworld$chunk; }

    @Inject(method = "setInfo", at = @At("RETURN"))
    private void ringworld$rememberMesh(@Coerce Object info, CallbackInfo cir) {
        ringworld$info = info;
    }

    @Override public Object ringworld$meshInfo() {
        return isBuilt() ? ringworld$info : null;
    }
}
