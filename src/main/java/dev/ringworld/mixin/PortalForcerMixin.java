package dev.ringworld.mixin;

import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingPortalDestinationBounds;
import dev.ringworld.world.RingWorldSettings;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.PortalForcer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Makes Overworld portal lookup and creation respect periodic X and finite Z. */
@Mixin(PortalForcer.class)
abstract class PortalForcerMixin {
    @Shadow @Final private ServerLevel level;

    /**
     * Vanilla uses one flat square POI query. Querying the two adjacent X
     * images as well makes a portal at C-1 visible from an anchor near zero,
     * while the returned owner remains canonical.
     */
    @Inject(method = "findClosestPortalPosition", at = @At("HEAD"), cancellable = true)
    private void ringworld$findPeriodicPortal(
            BlockPos approximateExitPos, boolean toNether, WorldBorder worldBorder,
            CallbackInfoReturnable<Optional<BlockPos>> cir) {
        if (level.dimension() == Level.NETHER && RingWorldServer.periodic(level)) {
            var ring = RingWorldServer.geometryFor(level);
            var anchor = new BlockPos(ring.wrapBlockX(approximateExitPos.getX()), approximateExitPos.getY(),
                    ring.wrapBlockZ(approximateExitPos.getZ()));
            // Stored links have already loaded and validated this block. No
            // other POI can be closer than the exact destination.
            if (worldBorder.isWithinBounds(anchor) && level.hasChunkAt(anchor)
                    && level.getBlockState(anchor).is(Blocks.NETHER_PORTAL)) {
                cir.setReturnValue(Optional.of(anchor));
                return;
            }
            PoiManager manager = level.getPoiManager();
            Set<BlockPos> exits = new LinkedHashSet<>();
            for (int dx : new int[]{0, -ring.circumferenceBlocks(), ring.circumferenceBlocks()})
                for (int dz : new int[]{0, -ring.widthBlocks(), ring.widthBlocks()}) {
                    var q = anchor.offset(dx, 0, dz);
                    if (q.getX() < -16 || q.getX() >= ring.circumferenceBlocks() + 16
                            || q.getZ() < -16 || q.getZ() >= ring.widthBlocks() + 16) continue;
                    manager.ensureLoadedAndValid(level, q, 16);
                    manager.getInSquare(type -> type.is(PoiTypes.NETHER_PORTAL), q, 16, PoiManager.Occupancy.ANY)
                            .map(PoiRecord::getPos).filter(worldBorder::isWithinBounds)
                            .filter(pos -> level.getBlockState(pos).is(Blocks.NETHER_PORTAL))
                            .forEach(exits::add);
                }
            cir.setReturnValue(exits.stream().min(Comparator.<BlockPos>comparingDouble(pos -> {
                double x = ring.shortestCircumferenceDelta(anchor.getX(), pos.getX());
                double z = ring.deltaZ(anchor.getZ(), pos.getZ());
                double y = pos.getY() - anchor.getY();
                return x*x + y*y + z*z;
            }).thenComparingInt(BlockPos::getY)));
            return;
        }
        if (level.dimension() != Level.OVERWORLD) return;
        RingGeometry geometry = RingWorldServer.geometryFor(level);
        int rimThickness = RingWorldSettings.get(level).wallStyle().thicknessBlocks();
        BlockPos anchor = RingPortalDestinationBounds.existingPortalAnchor(
                geometry, approximateExitPos, rimThickness);
        // Avoid three 128-block POI scans for an exact, live return link.
        // Leave the normal search intact for missing, stale or unsafe frames.
        if (dev.ringworld.server.RingNether.geometry(level.getServer()) != null
                && anchor.equals(approximateExitPos) && worldBorder.isWithinBounds(anchor)
                && RingPortalDestinationBounds.isSafePortalBlock(geometry, anchor, rimThickness)
                && level.hasChunkAt(anchor) && level.getBlockState(anchor).is(Blocks.NETHER_PORTAL)) {
            cir.setReturnValue(Optional.of(anchor));
            return;
        }
        int radius = toNether ? 16 : 128;
        PoiManager pois = level.getPoiManager();
        Set<BlockPos> candidates = new LinkedHashSet<>();

        for (BlockPos query : RingPortalDestinationBounds.periodicQueryAnchors(geometry, anchor)) {
            pois.ensureLoadedAndValid(level, query, radius);
            pois.getInSquare(type -> type.is(PoiTypes.NETHER_PORTAL), query, radius,
                            PoiManager.Occupancy.ANY)
                    .map(PoiRecord::getPos)
                    .map(pos -> new BlockPos(geometry.wrapBlockX(pos.getX()), pos.getY(), pos.getZ()))
                    .filter(worldBorder::isWithinBounds)
                    .filter(pos -> RingPortalDestinationBounds.isSafePortalBlock(
                            geometry, pos, rimThickness))
                    .filter(pos -> level.getBlockState(pos).hasProperty(BlockStateProperties.HORIZONTAL_AXIS))
                    .forEach(candidates::add);
        }

        cir.setReturnValue(candidates.stream()
                .min(Comparator.<BlockPos>comparingDouble(pos ->
                                RingPortalDestinationBounds.periodicDistanceSquared(geometry, anchor, pos))
                        .thenComparingInt(BlockPos::getY)));
    }

    /** Keeps the full vanilla 16-block placement sweep clear of either rim. */
    @ModifyVariable(method = "createPortal", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private BlockPos ringworld$normalizePortalCreationAnchor(BlockPos origin) {
        if (level.dimension() != Level.OVERWORLD) return origin;
        return RingPortalDestinationBounds.normalizeSearchAnchor(
                RingWorldServer.geometryFor(level), origin,
                RingWorldSettings.get(level).wallStyle().thicknessBlocks());
    }
}
