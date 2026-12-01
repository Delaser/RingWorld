package dev.ringworld.mixin;

import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingPortalDestinationBounds;
import dev.ringworld.world.RingWorldSettings;
import java.util.Comparator;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.portal.PortalForcer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Makes Overworld portal lookup and creation respect periodic X and finite Z. */
@Mixin(PortalForcer.class)
abstract class PortalForcerMixin {
    @Shadow @Final private ServerLevel level;

    /** Search adjacent images using the native radius, POI predicate, and occupancy. */
    @Redirect(method = "findPortalAround", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/village/poi/PoiManager;getInSquare(Ljava/util/function/Predicate;Lnet/minecraft/core/BlockPos;ILnet/minecraft/world/entity/ai/village/poi/PoiManager$Occupancy;)Ljava/util/stream/Stream;"))
    private Stream<PoiRecord> ringworld$periodicPortalPois(PoiManager pois, Predicate<Holder<PoiType>> predicate,
            BlockPos anchor, int radius, PoiManager.Occupancy occupancy) {
        if (level.dimension() != Level.OVERWORLD) return pois.getInSquare(predicate, anchor, radius, occupancy);
        RingGeometry geometry = RingWorldServer.geometryFor(level);
        int rim = RingWorldSettings.get(level).wallStyle().thicknessBlocks();
        return RingPortalDestinationBounds.periodicQueryAnchors(geometry, anchor).stream()
                .flatMap(query -> {
                    if (!query.equals(anchor)) pois.ensureLoadedAndValid(level, query, radius);
                    return pois.getInSquare(predicate, query, radius, occupancy);
                })
                .filter(poi -> RingPortalDestinationBounds.isSafePortalBlock(geometry, poi.getPos(), rim));
    }

    /** Preserve border, portal-axis, ticket and rectangle checks in the original method. */
    @Redirect(method = "findPortalAround", at = @At(value = "INVOKE",
            target = "Ljava/util/stream/Stream;sorted(Ljava/util/Comparator;)Ljava/util/stream/Stream;"))
    private Stream<PoiRecord> ringworld$sortByNearestImage(Stream<PoiRecord> pois, Comparator<PoiRecord> flat,
            BlockPos anchor, boolean toNether, WorldBorder border) {
        if (level.dimension() != Level.OVERWORLD) return pois.sorted(flat);
        RingGeometry geometry = RingWorldServer.geometryFor(level);
        return pois.sorted(Comparator.<PoiRecord>comparingDouble(poi ->
                        RingPortalDestinationBounds.periodicDistanceSquared(geometry, anchor, poi.getPos()))
                .thenComparingInt(poi -> poi.getPos().getY()));
    }

    /** Keeps the full vanilla 16-block placement sweep clear of either rim. */
    @ModifyVariable(method = {"findPortalAround", "createPortal"}, at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private BlockPos ringworld$normalizePortalCreationAnchor(BlockPos origin) {
        if (level.dimension() != Level.OVERWORLD) return origin;
        return RingPortalDestinationBounds.normalizeSearchAnchor(
                RingWorldServer.geometryFor(level), origin,
                RingWorldSettings.get(level).wallStyle().thicknessBlocks());
    }
}
