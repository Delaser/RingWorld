package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.render.RingDrawableSectionView;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingStreamingProxyCoverage;
import it.unimi.dsi.fastutil.longs.Long2ReferenceMap;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

/** Sodium includes unbuilt sections in its visibility traversal, before they can
 * contribute geometry to the draw lists. Use that traversal's frame stamp. */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager", remap = false)
abstract class SodiumSectionReadinessMixin implements RingDrawableSectionView {
    @Shadow @Final private ClientLevel level;
    @Shadow @Final private Long2ReferenceMap<RenderSection> sectionByPosition;
    @Shadow private int lastUpdatedFrame;

    @Override
    public boolean ringworld$hasCompiledSectionsInsideProxyHole(RingGeometry geometry,
            Vec3 cameraPosition, int effectiveChunks, double baseProxyOpaqueFromBlocks) {
        if (level != Minecraft.getInstance().level) return false;
        boolean visible = false;
        for (RenderSection section : sectionByPosition.values()) {
            if (section.getLastVisibleFrame() != lastUpdatedFrame) continue;
            int x = section.getChunkX();
            int z = section.getChunkZ();
            if (geometry.isExteriorChunkZ(z)) continue;
            visible = true;
            if (section.isBuilt() && !section.isDisposed()) continue;
            if (!RingStreamingProxyCoverage.intersectsNonOpaqueProxyRegion(
                    geometry, cameraPosition.x, cameraPosition.z, x * 16.0, x * 16.0 + 16,
                    z * 16.0, z * 16.0 + 16, baseProxyOpaqueFromBlocks)) continue;
            var chunk = level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
            if (chunk == null) return false;
            int index = level.getSectionIndexFromSectionY(section.getChunkY());
            if (index < 0 || index >= chunk.getSections().length || !chunk.getSection(index).hasOnlyAir()) return false;
        }
        return visible;
    }
}
