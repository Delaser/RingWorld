package dev.ringworld.client.render;

import dev.ringworld.world.RingGeometry;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.BitSet;

/** Conservative bounds of one complete triangle page, in the coordinates
 * of the actual position stream. Do not include its padding or index data. */
record RingSurfacePageBounds(float minX, float maxX, float minY, float maxY,
                             float minZ, float maxZ, double inner, double outer,
                             float lowFloor, float highFloor) {
    // At most eight correction chunks. Use the worst case over the whole
    // session, including the continuous reduction of the core in axis flight.
    private static final double MAX_CORE = 128.0;

    static RingSurfacePageBounds read(ByteBuffer buffer, int vertices, int stride) {
        if (stride != 24 || vertices < 1) return null;
        ByteBuffer data = buffer.slice().order(ByteOrder.nativeOrder());
        float x0 = Float.POSITIVE_INFINITY, y0 = x0, z0 = x0, r0 = x0, lo = x0;
        float x1 = -x0, y1 = x1, z1 = x1, r1 = x1, hi = x1;
        for (int i = 0; i < vertices; i++) {
            int p = i * 24;
            float x = data.getFloat(p), y = data.getFloat(p + 4), z = data.getFloat(p + 8);
            float rr = x * x + y * y;
            x0 = Math.min(x0, x);
            x1 = Math.max(x1, x);
            y0 = Math.min(y0, y);
            y1 = Math.max(y1, y);
            z0 = Math.min(z0, z);
            z1 = Math.max(z1, z);
            r0 = Math.min(r0, rr);
            r1 = Math.max(r1, rr);
            // The layer band can lower a ground vertex independently of
            // every adjacent crown. Mirror groundV in ring_surface.vsh.
            float v = data.getFloat(p + 16);
            if (Math.abs(v) >= 4.0F) {
                float floor = (float)Math.floor(v * 0.5) - Math.copySign(2.0F, v);
                lo = Math.min(lo, floor);
                hi = Math.max(hi, floor);
            }
        }
        return new RingSurfacePageBounds(x0, x1, y0, y1, z0, z1, Math.sqrt(r0), Math.sqrt(r1), lo, hi);
    }

    /**
     * A perspective triangle cannot enter the clip volume if every vertex
     * has negative clip W. Test only that plane. In particular do not test
     * the far plane, which the surface vertex shader deliberately replaces.
     * The matrix is captured before the physical ring rotation/translation.
     */
    static BitSet behindEye(RingSurfacePageKey[] pages, Matrix4fc view, RingGeometry geometry,
                          Vec3 eye, int worldTop, boolean correction) {
        // The draw callback may run later. Its mask belongs to this view
        // and must cover every page, including large and High meshes.
        BitSet hidden = new BitSet(pages.length);
        double radius = geometry.radius();
        if (geometry.toroidal() || radius > 65536.0 || Math.abs(eye.x) > 1048576.0
                || Math.abs(eye.z) > 1048576.0 || Math.abs(eye.y) > 65536.0
                || (correction && radius < worldTop - geometry.surfaceReferenceY() + 2.0 * MAX_CORE)) {
            return hidden;
        }
        double angle = geometry.wrapX(eye.x) / radius;
        double cos = Math.cos(angle), sin = Math.sin(angle);
        double x = view.m02() * cos - view.m12() * sin;
        double y = view.m02() * sin + view.m12() * cos;
        double z = view.m22();
        double shift = view.m32() + view.m12() * geometry.physicalRadiusAt(eye.y) - z * eye.z;
        double planeScale = Math.hypot(x, y);
        for (int i = 0; i < pages.length; i++) {
            var b = pages[i].bounds();
            if (b == null) continue;
            double near = b.inner, far = b.outer;
            double move = 0.0;
            if (b.lowFloor <= b.highFloor) {
                near = Math.min(near, geometry.physicalRadiusAt(b.highFloor));
                far = Math.max(far, geometry.physicalRadiusAt(b.lowFloor));
                move = Math.max(b.outer - near, far - b.inner);
            }
            if (near < 2.0 * MAX_CORE || far > 131072.0) continue;
            if (correction) {
                // In this range the corrected radius r is physical and the
                // near slope is 1/r. Relative to the ordinary linear angle,
                // the integral of the near-slope weight is at most the midpoint
                // of [core, 4*core]. A chord is never longer than its arc.
                move += 2.5 * MAX_CORE * Math.max(Math.abs(1.0 - near / radius), Math.abs(1.0 - far / radius));
            }
            double minDepth = shift + x * (x > 0 ? b.minX : b.maxX)
                    + y * (y > 0 ? b.minY : b.maxY) + z * (z > 0 ? b.minZ : b.maxZ);
            // Allow extra room for GPU float angle recovery and wrapping.
            if (minDepth > (move + 8.0) * planeScale + 8.0 * Math.abs(z) + 1.0) hidden.set(i);
        }
        return hidden;
    }
}
