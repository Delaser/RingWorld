package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.render.RingDrawableSectionView;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingStreamingProxyCoverage;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Capture the actual culler's visits. Its frame-stamped search frontier also
 * contains rejected nodes, which are never scheduled for compilation. */
@Pseudo
@Mixin(targets = {
        "net.caffeinemc.mods.sodium.client.render.chunk.lists.VisibleChunkCollector",
        "net.caffeinemc.mods.sodium.client.render.chunk.lists.SectionCollector"
}, remap = false)
abstract class SodiumVisibleSectionsMixin implements RingDrawableSectionView {
    @Unique private final ObjectArrayList<RenderSection> ringworld$visible = new ObjectArrayList<>();

    @Inject(method = "visit(Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSection;)V", at = @At("HEAD"))
    private void ringworld$observeSection(RenderSection section, CallbackInfo ci) {
        ringworld$visible.add(section);
    }

    // Sodium 0.8 can also visit sections with precomputed flags.
    // These are independent entry points, neither calls the other.
    @Inject(method = "visitWithFlags", at = @At("HEAD"), require = 0, allow = 1)
    private void ringworld$observeSectionWithFlags(RenderSection section, int flags, CallbackInfo ci) {
        ringworld$visible.add(section);
    }

    @Override
    public boolean ringworld$hasCompiledSectionsInsideProxyHole(RingGeometry geometry,
            Vec3 cameraPosition, int effectiveChunks, double baseProxyOpaqueFromBlocks) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return false;
        boolean visible = false;
        for (int i = 0; i < ringworld$visible.size(); i++) {
            RenderSection section = ringworld$visible.get(i);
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
