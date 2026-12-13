package dev.ringworld.platform.neoforge.compat.create610.mixin;

import dev.ringworld.server.RingNether;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.graph.TrackGraph;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610CarriageCoordinates;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackGraphAccess;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Selects a transient nearest image for carriage orientation and client placement. */
@Mixin(targets = "com.simibubi.create.content.trains.entity.Carriage$DimensionalCarriageEntity",
        remap = false)
public abstract class DimensionalCarriageEntityMixin {
    @Shadow @Final private Carriage this$0;

    @ModifyVariable(method = "alignEntity(Lcom/simibubi/create/content/trains/entity/"
                    + "CarriageContraptionEntity;)V",
            at = @At("STORE"), ordinal = 1,
            require = 1, expect = 1, allow = 1)
    private Vec3 ringworld$nearestRotationAnchor(
            Vec3 second,
            @Local(ordinal = 0) Vec3 first,
            @Local(argsOnly = true) CarriageContraptionEntity entity) {
        if (first == null || second == null
                || entity == null || !RingNether.periodic(entity.level().dimension())
                || this$0 == null || this$0.train == null) return second;
        TrackGraph graph = this$0.train.graph;
        if (!(graph instanceof RingCreate610TrackGraphAccess access)
                || !access.ringworld$trackReady()) return second;
        return RingCreate610CarriageCoordinates.nearestImage(
                second, first, access.ringworld$trackSchemaOrNull(), entity.level().dimension() == Level.NETHER);
    }

    // Create updates the entity directly from its graph on every client tick.
    // Keep the presentation chart chosen at spawn, including for seated players.
    @ModifyArg(method = "alignEntity(Lcom/simibubi/create/content/trains/entity/"
                    + "CarriageContraptionEntity;)V",
            at = @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/entity/"
                    + "CarriageContraptionEntity;setPos(Lnet/minecraft/world/phys/Vec3;)V"),
            index = 0, require = 1, expect = 1, allow = 1)
    private Vec3 ringworld$placeInCurrentChart(Vec3 position,
            @Local(argsOnly = true) CarriageContraptionEntity entity) {
        if (!entity.level().isClientSide || !RingNether.periodic(entity.level().dimension())
                || this$0.train == null
                || !(this$0.train.graph instanceof RingCreate610TrackGraphAccess graph)
                || !graph.ringworld$trackReady()) return position;
        return RingCreate610CarriageCoordinates.nearestImage(
                position, entity.position(), graph.ringworld$trackSchemaOrNull(), entity.level().dimension() == Level.NETHER);
    }
}
