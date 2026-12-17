package dev.ringworld.platform.neoforge.compat.create610.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import com.simibubi.create.content.trains.track.TrackVisual;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.visual.DynamicVisual;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import dev.engine_room.flywheel.lib.visual.SimpleDynamicVisual;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610ClientCoordinates;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610ClientDiagnostics;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackRenderDiagnostics;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackVisualAccess;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackVisualPoseTable;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Curves each exact TrackVisual instance around its own immutable native anchor. */
@Mixin(value = TrackVisual.class, remap = false)
abstract class TrackVisualMixin implements SimpleDynamicVisual, RingCreate610TrackVisualAccess {
    private static final String CONSTRUCTOR =
            "<init>(Ldev/engine_room/flywheel/api/visualization/VisualizationContext;"
                    + "Lcom/simibubi/create/content/trains/track/TrackBlockEntity;F)V";

    @Shadow @Final protected TrackBlockEntity blockEntity;
    @Shadow @Final protected BlockPos pos;
    @Shadow @Final protected BlockPos visualPos;
    @Shadow public abstract void collectCrumblingInstances(Consumer<Instance> consumer);

    @Unique private static final RingCreate610TrackVisualPoseTable.Access<TransformedInstance>
            ringworld$poseAccess = new RingCreate610TrackVisualPoseTable.Access<>() {
                @Override
                public Matrix4fc pose(TransformedInstance instance) {
                    return instance.pose;
                }

                @Override
                public void apply(TransformedInstance instance, Matrix4fc pose) {
                    instance.setTransform(pose).setChanged();
                }
            };
    @Unique private final RingCreate610TrackVisualPoseTable<TransformedInstance>
            ringworld$poses = new RingCreate610TrackVisualPoseTable<>();
    @Unique private static final AtomicBoolean ringworld$malformedWarning =
            new AtomicBoolean();

    @Inject(method = CONSTRUCTOR, at = @At("RETURN"), require = 1, expect = 1, allow = 1)
    private void ringworld$captureConstructed(
            VisualizationContext ignoredContext, TrackBlockEntity ignoredOwner,
            float ignoredPartialTick, CallbackInfo ci) {
        ringworld$captureNative();
    }

    @WrapMethod(method = "update(F)V", require = 1, expect = 1, allow = 1)
    private void ringworld$updateNativeGeneration(
            float partialTick, Operation<Void> original) {
        int priorInstances = ringworld$poses.updateNative(
                ringworld$poseAccess,
                () -> original.call(partialTick),
                consumer -> collectCrumblingInstances(consumer::accept),
                TransformedInstance.class);
        ringworld$recordInitialCapture(priorInstances);
    }

    @WrapMethod(method = "_delete()V", require = 1, expect = 1, allow = 1)
    private void ringworld$deleteNativeGeneration(Operation<Void> original) {
        int deleted = ringworld$poses.deleteNative(
                ringworld$poseAccess, original::call);
        RingCreate610TrackRenderDiagnostics.recordTrackInstanceDelete(
                pos, System.identityHashCode(this), deleted);
    }

    @Override
    public void beginFrame(DynamicVisual.Context context) {
        if (!RingCreate610ClientCoordinates.isOwningClientLevel(blockEntity)) {
            ringworld$poses.restoreNativeAndClear(ringworld$poseAccess);
            return;
        }
        var geometry = RingCreate610ClientDiagnostics.trackVisualGeometry(
                ClientRingState.terrainGeometry());
        Vec3i renderOrigin = new Vec3i(
                pos.getX() - visualPos.getX(),
                pos.getY() - visualPos.getY(),
                pos.getZ() - visualPos.getZ());
        if (geometry == null) {
            ringworld$poses.restoreNativeOrClear(ringworld$poseAccess);
            return;
        }
        int transformed = ringworld$poses.curve(
                ringworld$poseAccess, renderOrigin,
                context.camera().getPosition(), geometry);
        if (ringworld$poses.lastFrameMalformed() > 0
                && ringworld$malformedWarning.compareAndSet(false, true)) {
            dev.ringworld.RingWorldMod.LOGGER.warn(
                    "Qualified Create TrackVisual restored {} malformed/non-finite "
                            + "instance(s) to native pose; fixture qualification must fail "
                            + "unless transformed equals captured",
                    ringworld$poses.lastFrameMalformed());
        }
        RingCreate610TrackRenderDiagnostics.recordTrackVisualFrame(
                pos, System.identityHashCode(this), ringworld$poses.size(), transformed,
                ringworld$poses.captures(), ringworld$poses.frames());
    }

    @Unique
    private void ringworld$captureNative() {
        int priorInstances = ringworld$poses.size();
        ringworld$poses.captureExact(
                consumer -> collectCrumblingInstances(consumer::accept),
                TransformedInstance.class, ringworld$poseAccess);
        ringworld$recordInitialCapture(priorInstances);
    }

    @Unique
    private void ringworld$recordInitialCapture(int priorInstances) {
        if (priorInstances == 0)
            RingCreate610TrackRenderDiagnostics.recordTrackInstanceCapture(
                    pos, ringworld$poses.size());
    }

    @Override
    public RingCreate610TrackVisualPoseTable.Snapshot ringworld$trackVisualPoseSnapshot() {
        return ringworld$poses.snapshot(ringworld$poseAccess);
    }
}
