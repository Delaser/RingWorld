package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.SodiumListCoverage;
import dev.ringworld.client.render.RingDrawableSectionView;
import dev.ringworld.world.RingGeometry;
import me.jellysquid.mods.sodium.client.render.SodiumWorldRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(LevelRenderer.class)
abstract class SodiumSectionCoverageMixin implements RingDrawableSectionView {
    @Shadow @Nullable private Frustum capturedFrustum;

    public boolean ringworld$hasCompiledSectionsInsideProxyHole(RingGeometry geometry,
            Vec3 cameraPosition, int effectiveChunks, double baseProxyOpaqueFromBlocks) {
        var level = Minecraft.getInstance().level;
        if (capturedFrustum != null || level == null) return false;
        var renderer = SodiumWorldRenderer.instanceNullable();
        if (renderer == null) return false;
        var manager = ((SodiumWorldRendererAccessor) renderer).ringworld$manager();
        if (manager == null || manager.getRenderLists() == null) return false;
        var proof = ((SodiumListCoverage.Owner) manager.getRenderLists()).ringworld$coverage();
        return proof != null && proof.ready(geometry, cameraPosition, baseProxyOpaqueFromBlocks, key -> {
            var chunk = level.getChunkSource().getChunk(SectionPos.x(key), SectionPos.z(key), ChunkStatus.FULL, false);
            int i = level.getSectionIndexFromSectionY(SectionPos.y(key));
            return chunk != null && i >= 0 && i < chunk.getSectionsCount() && chunk.getSection(i).hasOnlyAir();
        });
    }
}
