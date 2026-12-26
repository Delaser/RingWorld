package dev.ringworld.compat.create608.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.RailwaySavedData;
import com.simibubi.create.content.trains.graph.TrackGraph;
import dev.ringworld.compat.create608.RingCreate608TrackGraphAccess;
import dev.ringworld.compat.create608.RingCreate608TrackRuntime;
import dev.ringworld.compat.create608.RingCreate608TrackSchemaNbt;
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
        var context = RingCreate608TrackRuntime.activeGraphContextOrNull();
        if (context != null) ringworld$trackSchema = context.schema();
    }

    @WrapMethod(method = "load(Lnet/minecraft/server/MinecraftServer;)"
            + "Lcom/simibubi/create/content/trains/RailwaySavedData;",
            require = 1, expect = 1, allow = 1)
    private static RailwaySavedData ringworld$loadWithTrackOwner(
            MinecraftServer server, Operation<RailwaySavedData> original) {
        RingTrackCompatibilitySchema schema =
                RingCreate608TrackRuntime.schemaFor(server.overworld());
        return RingCreate608TrackRuntime.withGraphContext(
                schema, true, () -> dev.ringworld.server.RingNether.withSavedGraphTopology(server, () -> original.call(server)));
    }

    @Inject(method = "load(Lnet/minecraft/nbt/CompoundTag;"
                    + ")"
                    + "Lcom/simibubi/create/content/trains/RailwaySavedData;",
            at = @At("HEAD"), require = 1, expect = 1, allow = 1)
    private static void ringworld$validateTrackRootBeforeRead(
            CompoundTag root,
            CallbackInfoReturnable<RailwaySavedData> cir) {
        var context = RingCreate608TrackRuntime.activeGraphContextOrNull();
        if (context == null)
            throw new IllegalStateException("Create track save load lacks RingWorld owner context");
        RingCreate608TrackSchemaNbt.validateFreshRoot(root, context.schema());
    }

    @Inject(method = "save(Lnet/minecraft/nbt/CompoundTag;"
                    + ")Lnet/minecraft/nbt/CompoundTag;",
            at = @At("RETURN"), require = 1, expect = 1, allow = 1)
    private void ringworld$writeTrackSchema(
            CompoundTag root,
            CallbackInfoReturnable<CompoundTag> cir) {
        if (ringworld$trackSchema == null)
            throw new IllegalStateException("Create track save has no validated RingWorld owner");
        for (TrackGraph graph : Create.RAILWAYS.trackNetworks.values()) {
            RingCreate608TrackGraphAccess access = (RingCreate608TrackGraphAccess) graph;
            if (access.ringworld$trackSchemaOrNull() == null)
                throw new IllegalStateException("Create track graph has no RingWorld schema");
            ringworld$trackSchema.requireCompatible(access.ringworld$trackSchemaOrNull());
            if (!access.ringworld$trackReady())
                throw new IllegalStateException("server Create track graph is not ready for save");
        }
        CompoundTag result = cir.getReturnValue();
        RingCreate608TrackSchemaNbt.writeFreshRoot(result, ringworld$trackSchema);
        RingCreate608TrackSchemaNbt.validateFreshRoot(result, ringworld$trackSchema);
    }
}
