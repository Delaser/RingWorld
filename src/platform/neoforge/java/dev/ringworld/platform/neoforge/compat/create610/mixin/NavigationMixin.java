package dev.ringworld.platform.neoforge.compat.create610.mixin;

import dev.ringworld.server.RingNether;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.trains.entity.Navigation;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNodeLocation;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackGraphAccess;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackRuntime;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;

/** Makes only Create's A* X heuristic periodic; native path costs and Y/Z stay unchanged. */
@Mixin(value = Navigation.class, remap = false)
public abstract class NavigationMixin {
    @ModifyExpressionValue(
            method = "search(DDZLjava/util/ArrayList;"
                    + "Lcom/simibubi/create/content/trains/entity/Navigation$StationTest;)V",
            slice = @Slice(
                    from = @At(value = "FIELD", target = "Lcom/simibubi/create/content/trains/"
                            + "station/GlobalStation;edgeLocation:Lnet/createmod/catnip/data/Couple;"),
                    to = @At(value = "NEW", target = "com/simibubi/create/content/trains/"
                            + "entity/Navigation$FrontierEntry", ordinal = 1)),
            at = @At(value = "INVOKE", target = "Ljava/lang/Math;abs(D)D", ordinal = 0),
            require = 1, expect = 1, allow = 1)
    private double ringworld$periodicRemainingX(
            double original,
            @Local(name = "graph") TrackGraph graph,
            @Local(name = "newNodePosition") Vec3 newNodePosition,
            @Local(name = "destinationNode") TrackNodeLocation destinationNode) {
        if (graph == null || newNodePosition == null || destinationNode == null
                || !RingNether.periodic(destinationNode.dimension)) return original;
        RingCreate610TrackGraphAccess access = (RingCreate610TrackGraphAccess) graph;
        if (!access.ringworld$trackReady()) return original;
        double destinationX = destinationNode.getLocation().x;
        double image = RingCreate610TrackRuntime.nearestPeriodicX(
                destinationX, newNodePosition.x, access.ringworld$trackSchemaOrNull());
        return Math.abs(newNodePosition.x - image);
    }
}
