package dev.ringworld.platform.neoforge.compat.create610.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.track.TrackPropagator;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = TrackPropagator.class, remap = false)
public abstract class TrackPropagatorMixin {
    @WrapMethod(method = "onRailAdded(Lnet/minecraft/world/level/LevelAccessor;"
            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)"
            + "Lcom/simibubi/create/content/trains/graph/TrackGraph;",
            require = 1, expect = 1, allow = 1)
    private static TrackGraph ringworld$withAddedTrackOwner(
            LevelAccessor level, BlockPos pos, BlockState state,
            Operation<TrackGraph> original) {
        return RingCreate610TrackRuntime.withServerGraphContext(
                level, () -> original.call(level, pos, state));
    }

    @WrapMethod(method = "onRailRemoved(Lnet/minecraft/world/level/LevelAccessor;"
            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V",
            require = 1, expect = 1, allow = 1)
    private static void ringworld$withRemovedTrackOwner(
            LevelAccessor level, BlockPos pos, BlockState state,
            Operation<Void> original) {
        RingCreate610TrackRuntime.withServerGraphContext(
                level, () -> original.call(level, pos, state));
    }
}
