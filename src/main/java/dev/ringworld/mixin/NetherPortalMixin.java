package dev.ringworld.mixin;

import dev.ringworld.server.RingNether;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingPortalDestinationBounds;
import dev.ringworld.world.RingTorusPortals;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.BlockUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.portal.DimensionTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(NetherPortalBlock.class)
abstract class NetherPortalMixin {
    @Unique private static BlockPos ringworld$frame(ServerLevel world, BlockPos entry) {
        var state = world.getBlockState(entry);
        if (!state.is(Blocks.NETHER_PORTAL)) return entry;
        var axis = state.getValue(NetherPortalBlock.AXIS);
        var pos = BlockUtil.getLargestRectangleAround(entry, axis, 21, net.minecraft.core.Direction.Axis.Y, 21,
                p -> world.getBlockState(p) == state).minCorner;
        var ring = RingWorldServer.geometryFor(world);
        return new BlockPos(ring.wrapBlockX(pos.getX()), pos.getY(), ring.wrapBlockZ(pos.getZ()));
    }

    @ModifyVariable(method = "getExitPortal", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private BlockPos ringworld$rotatePortal(BlockPos vanilla, ServerLevel destination, Entity entity, BlockPos entry) {
        var ring = RingNether.geometry(destination.getServer());
        if (ring == null || !(entity.level() instanceof ServerLevel source) || !RingWorldServer.periodic(source)) return vanilla;
        var frame = ringworld$frame(source, entry);
        var stored = RingTorusPortals.get(source).lookup(frame);
        if (stored != null && destination.getWorldBorder().isWithinBounds(stored)
                && destination.getBlockState(stored).is(Blocks.NETHER_PORTAL)) return stored;
        var pos = RingTorusPortals.target(ring, frame, destination.dimension() == Level.NETHER);
        return destination.getWorldBorder().clampToBounds(pos.getX(), pos.getY(), pos.getZ());
    }

    @Inject(method = "getDimensionTransitionFromExit", at = @At("RETURN"), cancellable = true)
    private static void ringworld$linkFrames(Entity entity, BlockPos entry, BlockUtil.FoundRectangle exit,
            ServerLevel destination, DimensionTransition.PostDimensionTransition post, CallbackInfoReturnable<DimensionTransition> cir) {
        if (cir.getReturnValue() == null || !RingWorldServer.periodic(destination)
                || RingNether.geometry(destination.getServer()) == null
                || !(entity.level() instanceof ServerLevel source) || !RingWorldServer.periodic(source)) return;
        var a = ringworld$frame(source, entry);
        var b = ringworld$frame(destination, exit.minCorner);
        RingTorusPortals.get(source).remember(a, b);
        RingTorusPortals.get(destination).remember(b, a);

        var transition = cir.getReturnValue();
        var arrival = RingPortalDestinationBounds.canonicalArrival(
                RingWorldServer.geometryFor(destination), transition.pos());
        if (arrival != transition.pos()) {
            cir.setReturnValue(new DimensionTransition(transition.newLevel(), arrival, transition.speed(),
                    transition.yRot(), transition.xRot(), transition.missingRespawnBlock(),
                    transition.postDimensionTransition()));
        }
    }
}
