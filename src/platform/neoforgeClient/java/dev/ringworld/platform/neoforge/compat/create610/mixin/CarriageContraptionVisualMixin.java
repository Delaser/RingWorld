package dev.ringworld.platform.neoforge.compat.create610.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.CarriageBogey;
import com.simibubi.create.content.trains.entity.CarriageContraptionVisual;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntityRenderer;
import com.simibubi.create.content.trains.entity.CarriageCouplingRenderer;
import com.simibubi.create.content.trains.bogey.BogeyVisual;
import dev.engine_room.flywheel.api.visual.DynamicVisual;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610CarriageBogeyEmbedding;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610ContraptionStructureAccess;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610FlywheelTransform;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Curves Create's root-context carriage bogey instances without changing native animation. */
@Mixin(value = CarriageContraptionVisual.class, remap = false)
abstract class CarriageContraptionVisualMixin {
    private static final String CONSTRUCTOR =
            "<init>(Ldev/engine_room/flywheel/api/visualization/VisualizationContext;"
                    + "Lcom/simibubi/create/content/trains/entity/CarriageContraptionEntity;F)V";

    @Unique private static final AtomicBoolean ringworld$malformedWarning =
            new AtomicBoolean();
    @Unique private RingCreate610CarriageBogeyEmbedding ringworld$bogeyEmbedding;
    @Unique private CarriageContraptionEntity ringworld$carriageEntity;
    @Unique private VisualizationContext ringworld$rootContext;
    @Shadow private int numBogeys;
    @Shadow @Final private CarriageBogey[] bogeys;
    @Shadow @Final private BogeyVisual[] visuals;

    @Inject(method = CONSTRUCTOR,
            at = @At(value = "INVOKE",
                    target = "Lcom/simibubi/create/content/trains/entity/"
                            + "CarriageContraptionVisual;animate(F)V"),
            require = 1, expect = 1, allow = 1)
    private void ringworld$createBogeyEmbedding(
            VisualizationContext context, CarriageContraptionEntity entity,
            float partialTick, CallbackInfo ci) {
        ringworld$carriageEntity = entity;
        ringworld$rootContext = context;
        if (!ringworld$ownsCurrentOverworld(entity)) return;
        ringworld$bogeyEmbedding = new RingCreate610CarriageBogeyEmbedding(context);
        ringworld$updateBogeyEmbedding(partialTick);
    }

    @WrapOperation(method = CONSTRUCTOR,
            at = @At(value = "INVOKE",
                    target = "Lcom/simibubi/create/content/trains/entity/"
                            + "CarriageContraptionVisual;animate(F)V"),
            require = 1, expect = 1, allow = 1)
    private void ringworld$cleanupFailedConstruction(
            CarriageContraptionVisual visual, float partialTick,
            Operation<Void> original) {
        try {
            original.call(visual, partialTick);
        } catch (RuntimeException | Error failure) {
            if (ringworld$bogeyEmbedding != null) {
                ringworld$bogeyEmbedding.deleteSuppressing(failure);
                ringworld$bogeyEmbedding = null;
            }
            throw failure;
        }
    }

    @Redirect(method = "checkCarriage(F)Z",
            at = @At(value = "FIELD",
                    target = "Lcom/simibubi/create/content/trains/entity/"
                            + "CarriageContraptionVisual;visualizationContext:"
                            + "Ldev/engine_room/flywheel/api/visualization/VisualizationContext;"),
            require = 1, expect = 1, allow = 1)
    private VisualizationContext ringworld$bogeyContext(CarriageContraptionVisual ignored) {
        return ringworld$bogeyEmbedding == null
                ? ringworld$rootContext : ringworld$bogeyEmbedding.context();
    }

    @Inject(method = "beginFrame(Ldev/engine_room/flywheel/api/visual/"
                    + "DynamicVisual$Context;)V",
            at = @At(value = "INVOKE",
                    target = "Lcom/simibubi/create/content/trains/entity/"
                            + "CarriageContraptionVisual;animate(F)V"),
            require = 1, expect = 1, allow = 1)
    private void ringworld$updateBogeyEmbedding(
            DynamicVisual.Context context, CallbackInfo ci) {
        ringworld$updateBogeyEmbedding(context.partialTick());
        ringworld$updateStructureLight(context.partialTick());
    }

    @Inject(method = "beginFrame(Ldev/engine_room/flywheel/api/visual/"
                    + "DynamicVisual$Context;)V",
            at = @At(value = "INVOKE",
                    target = "Lcom/simibubi/create/content/trains/entity/"
                            + "CarriageContraptionVisual;animate(F)V",
                    shift = At.Shift.AFTER),
            require = 1, expect = 1, allow = 1)
    private void ringworld$updateCouplingAnchors(
            DynamicVisual.Context context, CallbackInfo ci) {
        CarriageContraptionEntity entity = ringworld$carriageEntity;
        if (!ringworld$ownsCurrentOverworld(entity) || ClientRingState.terrainGeometry() == null) return;
        var carriage = entity.getCarriage();
        if (carriage == null) return;

        float partialTick = context.partialTick();
        for (int i = 0; i < numBogeys; i++) {
            CarriageBogey bogey = bogeys[i];
            BogeyVisual visual = visuals[i];
            if (bogey != null && visual != null) {
                visual.updateLight(CarriageContraptionEntityRenderer.getBogeyLightCoords(
                        entity, bogey, partialTick));
            }
        }

        Vec3i renderOrigin = ringworld$rootContext.renderOrigin();
        Vec3 position = RingCreate610FlywheelTransform.recoverVisualWorldPosition(
                entity.xOld, entity.yOld, entity.zOld,
                entity.getX(), entity.getY(), entity.getZ(),
                partialTick, renderOrigin);
        if (position == null) return;
        float viewYRot = entity.getViewYRot(partialTick);
        float viewXRot = entity.getViewXRot(partialTick);
        int bogeySpacing = carriage.bogeySpacing;
        var leading = carriage.leadingBogey();
        leading.updateCouplingAnchor(position, viewXRot, viewYRot,
                bogeySpacing, partialTick, true);
        if (carriage.isOnTwoBogeys()) {
            var trailing = carriage.trailingBogey();
            trailing.updateCouplingAnchor(position, viewXRot, viewYRot,
                    bogeySpacing, partialTick, false);
        } else {
            leading.updateCouplingAnchor(position, viewXRot, viewYRot,
                    bogeySpacing, partialTick, false);
        }
    }

    @WrapMethod(method = "_delete()V", require = 1, expect = 1, allow = 1)
    private void ringworld$deleteBogeyEmbedding(Operation<Void> original) {
        Throwable primary = null;
        try {
            original.call();
        } catch (RuntimeException | Error failure) {
            primary = failure;
            throw failure;
        } finally {
            if (ringworld$bogeyEmbedding != null) {
                if (primary == null) ringworld$bogeyEmbedding.delete();
                else ringworld$bogeyEmbedding.deleteSuppressing(primary);
                ringworld$bogeyEmbedding = null;
            }
            ringworld$carriageEntity = null;
            ringworld$rootContext = null;
        }
    }

    @Unique
    private void ringworld$updateBogeyEmbedding(float partialTick) {
        if (ringworld$bogeyEmbedding == null) return;
        CarriageContraptionEntity entity = ringworld$carriageEntity;
        if (!ringworld$ownsCurrentOverworld(entity)) {
            ringworld$bogeyEmbedding.identity();
            return;
        }
        var geometry = ClientRingState.terrainGeometry();
        if (geometry == null) {
            ringworld$bogeyEmbedding.identity();
            return;
        }
        Minecraft client = Minecraft.getInstance();
        Vec3i renderOrigin = ringworld$rootContext.renderOrigin();
        Vec3 anchor = entity.getPosition(partialTick);
        if (!ringworld$bogeyEmbedding.update(
                anchor, client.gameRenderer.getMainCamera().getPosition(),
                renderOrigin, geometry)
                && ringworld$malformedWarning.compareAndSet(false, true)) {
            dev.ringworld.RingWorldMod.LOGGER.warn(
                    "Qualified Create carriage bogey embedding received malformed/non-finite "
                            + "render inputs and restored the native flat pose");
        }
    }

    @Unique
    private void ringworld$updateStructureLight(float partialTick) {
        CarriageContraptionEntity entity = ringworld$carriageEntity;
        if (!ringworld$ownsCurrentOverworld(entity) || ClientRingState.terrainGeometry() == null) return;
        TransformedInstance structure =
                ((RingCreate610ContraptionStructureAccess) this).ringworld$structureInstance();
        if (structure == null) return;
        structure.light(CarriageCouplingRenderer.getPackedLightCoords(entity, partialTick));
        structure.setChanged();
    }

    @Unique
    private static boolean ringworld$ownsCurrentOverworld(CarriageContraptionEntity entity) {
        Minecraft client = Minecraft.getInstance();
        return entity != null && client.level != null && entity.level() == client.level
                && client.level.isClientSide
                && dev.ringworld.server.RingNether.periodic(client.level.dimension());
    }
}
