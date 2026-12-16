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
import net.minecraft.world.level.portal.PortalInfo;
import org.spongepowered.asm.mixin.Shadow;
import net.minecraft.world.level.border.WorldBorder;
import java.util.Optional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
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

    @Shadow protected BlockPos portalEntrancePos;

    @org.spongepowered.asm.mixin.injection.ModifyArg(
            method = "findDimensionEntryPoint",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getExitPortal("
                    + "Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;"
                    + "ZLnet/minecraft/world/level/border/WorldBorder;)Ljava/util/Optional;"), index = 1)
    private BlockPos ringworld$rotatePortal(ServerLevel destination, BlockPos vanilla,
                                            boolean toNether, WorldBorder border) {
        Entity entity = (Entity) (Object) this;
        BlockPos entry = portalEntrancePos;
        if (entry == null) return vanilla;
        var ring = RingNether.geometry(destination.getServer());
        if (ring == null || !(entity.level() instanceof ServerLevel source) || !RingWorldServer.periodic(source)) return vanilla;
        var frame = ringworld$frame(source, entry);
        var stored = RingTorusPortals.get(source).lookup(frame);
        if (stored != null && destination.getWorldBorder().isWithinBounds(stored)
                && destination.getBlockState(stored).is(Blocks.NETHER_PORTAL)) return stored;
        var pos = RingTorusPortals.target(ring, frame, destination.dimension() == Level.NETHER);
        return destination.getWorldBorder().clampToBounds(pos.getX(), pos.getY(), pos.getZ());
    }

    @Inject(method = "findDimensionEntryPoint", at = @At("RETURN"), cancellable = true)
    private void ringworld$linkFrames(ServerLevel destination,
            CallbackInfoReturnable<PortalInfo> cir) {
        Entity entity = (Entity) (Object) this;
        if (cir.getReturnValue() == null || RingNether.geometry(destination.getServer()) == null
                || portalEntrancePos == null || !RingWorldServer.periodic(destination)
                || !(entity.level() instanceof ServerLevel source) || !RingWorldServer.periodic(source)) return;
        var info = cir.getReturnValue();
        var arrival = RingPortalDestinationBounds.canonicalArrival(
                RingWorldServer.geometryFor(destination), info.pos);
        if (arrival != info.pos) {
            cir.setReturnValue(new PortalInfo(arrival, info.speed, info.yRot, info.xRot));
        }
        var exit = BlockPos.containing(arrival);
        if (!destination.getBlockState(exit).is(Blocks.NETHER_PORTAL)) return;
        var a = ringworld$frame(source, portalEntrancePos);
        var b = ringworld$frame(destination, exit);
        RingTorusPortals.get(source).remember(a, b);
        RingTorusPortals.get(destination).remember(b, a);
    }
}
