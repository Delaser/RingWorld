package dev.ringworld.client.mixin;

import dev.ringworld.client.render.RingDrawableSectionView;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingStreamingProxyCoverage;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Reads the native drawable list after the current frame's chunk uploads. */
@Mixin(LevelRenderer.class)
abstract class VanillaSectionCoverageMixin implements RingDrawableSectionView {
    @Shadow @Final private ObjectArrayList<?> renderChunksInFrustum;
    @Shadow @Nullable private Frustum capturedFrustum;

    @Override
    public boolean ringworld$hasCompiledSectionsInsideProxyHole(
            RingGeometry geometry, Vec3 cameraPosition, int effectiveChunks,
            double baseProxyOpaqueFromBlocks) {
        ClientLevel level = Minecraft.getInstance().level;
        if (capturedFrustum != null || level == null || renderChunksInFrustum.isEmpty()) {
            return false;
        }

        for (Object info : renderChunksInFrustum) {
            var section = ((RenderChunkInfoAccessor) info).ringworld$chunk();
            BlockPos origin = section.getOrigin();
            int chunkX = origin.getX() >> 4;
            int chunkZ = origin.getZ() >> 4;
            // The finite-band view graph can retain exterior placeholders so
            // traversal reaches real rim sections. They never own live ring
            // terrain and have no LevelChunk to compile.
            if (geometry.isExteriorChunkZ(chunkZ)) {
                continue;
            }
            if (section.getCompiledChunk()
                    != ChunkRenderDispatcher.CompiledChunk.UNCOMPILED) {
                continue;
            }
            var bounds = section.getBoundingBox();
            if (!RingStreamingProxyCoverage.intersectsNonOpaqueProxyRegion(
                    geometry, cameraPosition.x, cameraPosition.z,
                    bounds.minX, bounds.maxX, bounds.minZ, bounds.maxZ,
                    baseProxyOpaqueFromBlocks)) {
                continue;
            }

            LevelChunk chunk = level.getChunkSource().getChunk(
                    chunkX, chunkZ, ChunkStatus.FULL, false);
            if (chunk == null) {
                return false;
            }
            int sectionIndex = level.getSectionIndex(origin.getY());
            if (sectionIndex < 0 || sectionIndex >= chunk.getSections().length) {
                return false;
            }
            if (chunk.getSection(sectionIndex).hasOnlyAir()) {
                continue;
            }

            return false;
        }
        return true;
    }
}
