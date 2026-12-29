package dev.ringworld.client.render;

import dev.ringworld.world.RingGeometry;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

import java.nio.ByteBuffer;

/** Each upload allocates just its own triangles. Some drivers commit the entire allocation on first write. */
final class RingSurfaceBuffers implements AutoCloseable {
    static final int PAGE_VERTICES = RingSurfacePageIndices.PAGE_VERTICES;
    final RingSurfaceGpu.MeshPage[] pages;
    final RingSurfacePageKey.Layout layout;
    private final RingSurfacePageKey[] keys;
    private int nextPage;
    private int nextSource;

    RingSurfaceBuffers(RingSurfacePageKey.Layout layout) {
        this.layout = layout;
        keys = layout.keys();
        pages = new RingSurfaceGpu.MeshPage[keys.length];
    }

    java.util.BitSet behindEye(Matrix4fc view, RingGeometry geometry, Vec3 eye, int worldTop, boolean correction) {
        return RingSurfacePageBounds.behindEye(keys, view, geometry, eye, worldTop, correction);
    }

    /** Leave identical pages in the displayed mesh until the entire build can publish. */
    boolean uploadNext(RingSurfacePackedMesh packed, RingSurfaceBuffers displayed) {
        while (nextPage < pages.length) {
            var key = keys[nextPage];
            if (layout.patch().skipsPage(nextPage)) {
                if (displayed == null || nextPage >= displayed.keys.length || key != displayed.keys[nextPage]) {
                    throw new IllegalStateException("displayed surface changed during patch upload");
                }
                nextPage++;
                continue;
            }
            // Even a packed page that compares equal used a source slot.
            int sourcePage = nextSource++;
            if (displayed != null && nextPage < displayed.keys.length && key.equals(displayed.keys[nextPage])) {
                nextPage++;
                continue;
            }
            int stride = key.stride();
            ByteBuffer source = packed.page(sourcePage);
            int origin = source.position();
            int vertices = key.unique() == 0 ? key.count() : key.unique();
            int length = vertices * stride;
            pages[nextPage] = RingSurfaceGpu.uploadPage(source.slice(origin, length),
                    key.unique() == 0 ? null : source.slice(origin + length, key.count() * Short.BYTES));
            nextPage++;
            return true;
        }
        return false;
    }

    int finish(RingSurfaceBuffers displayed) {
        if (nextPage != pages.length) throw new IllegalStateException("surface upload still in progress");
        return RingSurfacePageKey.takeUnchanged(pages, displayed == null ? null : displayed.pages);
    }

    @Override public void close() {
        for (var page : pages) if (page != null) page.close();
    }
}
