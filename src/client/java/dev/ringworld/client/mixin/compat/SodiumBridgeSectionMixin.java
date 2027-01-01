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
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.RenderSection", remap = false)
abstract class SodiumBridgeSectionMixin implements SodiumMeshBridge.Section {
    @Shadow public abstract void setPendingUpdate(int type, long since);
    @Shadow public abstract boolean consumeFade();
    @Shadow public abstract boolean isInvisible();
    @Shadow public abstract boolean isBuilt();

    @Unique private Object ringworld$info;
    @Unique private LevelChunk ringworld$chunk;

    @Override public void ringworld$own(LevelChunk owner) { ringworld$chunk = owner; }
    @Override public LevelChunk ringworld$owner() { return ringworld$chunk; }

    @Inject(method = "setInfo", at = @At("RETURN"))
    private void ringworld$rememberMesh(@Coerce Object info, CallbackInfoReturnable<Integer> cir) {
        ringworld$info = info;
    }

    @Override public Object ringworld$airInfo() {
        return isBuilt() && isInvisible() ? ringworld$info : null;
    }

    @Override public Object ringworld$meshInfo() {
        return isBuilt() && !isInvisible() ? ringworld$info : null;
    }

    @Override public void ringworld$refreshMesh() {
        // This is a new section but it already has a visible mesh. Do not
        // fade it again when the new build and translucent sorter arrive.
        consumeFade();
        setPendingUpdate(SodiumMeshBridge.INITIAL_BUILD, System.nanoTime());
    }
}
