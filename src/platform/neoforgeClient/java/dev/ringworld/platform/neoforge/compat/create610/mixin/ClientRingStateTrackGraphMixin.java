package dev.ringworld.platform.neoforge.compat.create610.mixin;

import dev.ringworld.client.ClientRingState;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackClientLifecycle;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610ClientLevelIdentity;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingSkyProfile;
import dev.ringworld.world.RingWallStyle;
import dev.ringworld.world.RingWorldGenerationSettings;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClientRingState.class, remap = false)
public abstract class ClientRingStateTrackGraphMixin {
    // The login payload calls the full setter directly. The shorter overloads delegate here.
    @Inject(method = "set(Ldev/ringworld/world/RingGeometry;IIILdev/ringworld/world/RingWallStyle;"
            + "Ldev/ringworld/world/RingSkyProfile;Ldev/ringworld/world/RingWorldGenerationSettings;JIJ)V",
            at = @At("RETURN"),
            require = 1, expect = 1, allow = 1)
    private static void ringworld$reconcileTrackGraphs(
            RingGeometry newGeometry, int wallHeightBlocks, int surfaceReferenceY,
            int terrainNoiseMapping, RingWallStyle wallStyle, RingSkyProfile skyProfile,
            RingWorldGenerationSettings generation, long seed, int formatVersion,
            long layoutFingerprint, CallbackInfo ci) {
        RingCreate610ClientLevelIdentity.install(Minecraft.getInstance().level);
        RingCreate610TrackClientLifecycle.reconcile(newGeometry);
    }

    @Inject(method = "clear()V", at = @At("HEAD"), require = 1, expect = 1, allow = 1)
    private static void ringworld$quarantineTrackGraphsBeforeClear(CallbackInfo ci) {
        try {
            RingCreate610TrackClientLifecycle.clearBeforeCoreState();
        } finally {
            RingCreate610ClientLevelIdentity.clear();
        }
    }
}
