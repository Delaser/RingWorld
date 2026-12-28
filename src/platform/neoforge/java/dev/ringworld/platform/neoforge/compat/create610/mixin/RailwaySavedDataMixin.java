package dev.ringworld.platform.neoforge.compat.create610.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.RailwaySavedData;
import com.simibubi.create.content.trains.graph.TrackGraph;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackGraphAccess;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackRuntime;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackSchemaNbt;
import dev.ringworld.server.RingNether;
import dev.ringworld.world.RingTrackCompatibilitySchema;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = RailwaySavedData.class, remap = false)
public abstract class RailwaySavedDataMixin {
    @Unique private RingTrackCompatibilitySchema ringworld$trackSchema;

    @Inject(method = "<init>()V", at = @At("RETURN"), require = 1, expect = 1, allow = 1)
    private void ringworld$captureTrackSchema(CallbackInfo ci) {
        var context = RingCreate610TrackRuntime.activeGraphContextOrNull();
        if (context != null) ringworld$trackSchema = context.schema();
    }

    @WrapMethod(method = "load(Lnet/minecraft/server/MinecraftServer;)"
            + "Lcom/simibubi/create/content/trains/RailwaySavedData;",
            require = 1, expect = 1, allow = 1)
    private static RailwaySavedData ringworld$loadWithTrackOwner(
            MinecraftServer server, Operation<RailwaySavedData> original) {
        RingTrackCompatibilitySchema schema =
                RingCreate610TrackRuntime.schemaFor(server.overworld());
        // Create opens every dimension's track graph from the Overworld load event.
        // Keep validation and edge construction in the same saved topology.
        return RingNether.withSavedGraphTopology(server, () ->
                RingCreate610TrackRuntime.withGraphContext(schema, true, () -> original.call(server)));
    }

    @Inject(method = "load(Lnet/minecraft/nbt/CompoundTag;"
                    + "Lnet/minecraft/core/HolderLookup$Provider;)"
                    + "Lcom/simibubi/create/content/trains/RailwaySavedData;",
            at = @At("HEAD"), require = 1, expect = 1, allow = 1)
    private static void ringworld$validateTrackRootBeforeRead(
            CompoundTag root, HolderLookup.Provider registries,
            CallbackInfoReturnable<RailwaySavedData> cir) {
        var context = RingCreate610TrackRuntime.activeGraphContextOrNull();
        if (context == null)
            throw new IllegalStateException("Create track save load lacks RingWorld owner context");
        RingCreate610TrackSchemaNbt.validateFreshRoot(root, context.schema());
    }

    @Inject(method = "save(Lnet/minecraft/nbt/CompoundTag;"
                    + "Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/nbt/CompoundTag;",
            at = @At("RETURN"), require = 1, expect = 1, allow = 1)
    private void ringworld$writeTrackSchema(
            CompoundTag root, HolderLookup.Provider registries,
            CallbackInfoReturnable<CompoundTag> cir) {
        if (ringworld$trackSchema == null)
            throw new IllegalStateException("Create track save has no validated RingWorld owner");
        for (TrackGraph graph : Create.RAILWAYS.trackNetworks.values()) {
            RingCreate610TrackGraphAccess access = (RingCreate610TrackGraphAccess) graph;
            if (access.ringworld$trackSchemaOrNull() == null)
                throw new IllegalStateException("Create track graph has no RingWorld schema");
            ringworld$trackSchema.requireCompatible(access.ringworld$trackSchemaOrNull());
            if (!access.ringworld$trackReady())
                throw new IllegalStateException("server Create track graph is not ready for save");
        }
        CompoundTag result = cir.getReturnValue();
        RingCreate610TrackSchemaNbt.writeFreshRoot(result, ringworld$trackSchema);
        RingCreate610TrackSchemaNbt.validateFreshRoot(result, ringworld$trackSchema);
    }
}
