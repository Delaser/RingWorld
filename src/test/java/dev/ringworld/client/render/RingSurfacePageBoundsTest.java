package dev.ringworld.client.render;

import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingNearbyProjection;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.BitSet;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class RingSurfacePageBoundsTest {
    private static RingSurfacePageKey page(RingGeometry g, Vec3[] points, int floorDrop) {
        var bytes = ByteBuffer.allocate(4 + points.length * 24).order(ByteOrder.nativeOrder()).position(4);
        for (var point : points) {
            double angle = point.x / g.radius(), radius = g.physicalRadiusAt(point.y);
            int floor = (int) point.y - floorDrop;
            float v = floorDrop == 0 ? 0.25F : 2 * floor + (floor < 0 ? -4 : 4) + 0.25F;
            bytes.putFloat((float) (radius * Math.sin(angle))).putFloat((float) (-radius * Math.cos(angle)))
                    .putFloat((float) point.z).putFloat(0.5F).putFloat(v).putInt(-1);
        }
        bytes.flip().position(4);
        return RingSurfacePageKey.compute(bytes, points.length, new int[1])[0];
    }

    @Test void onlyEntirelyHiddenPagesAreRejected() {
        var g = new RingGeometry(256, 16384);
        var a = new Vec3(0, 64, 64);
        var b = new Vec3(0, 64, -64);
        var hide = page(g, new Vec3[]{a, a, a}, 0);
        var keys = new RingSurfacePageKey[]{hide, page(g, new Vec3[]{a, a, b}, 0), page(g, new Vec3[]{b, b, b}, 0)};
        var eye = new Vec3(0, 64, 0);
        assertEquals(BitSet.valueOf(new long[]{1}), RingSurfacePageBounds.behindEye(keys, new Matrix4f(), g, eye, 320, true));
        assertEquals(BitSet.valueOf(new long[]{4}), RingSurfacePageBounds.behindEye(keys, new Matrix4f().rotateY((float) Math.PI), g, eye, 320, false));
        // A non-physical radius, an unsupported layout and a nonstandard format fail open.
        assertEquals(new BitSet(), RingSurfacePageBounds.behindEye(keys, new Matrix4f(), g, eye, 2800, true));
        assertEquals(new BitSet(), RingSurfacePageBounds.behindEye(keys, new Matrix4f(), g.netherTorus(), eye, 320, false));
        assertNull(RingSurfacePageBounds.read(ByteBuffer.allocate(32), 1, 32));
    }

    @Test void wideAtlasMasksKeepAllPagesAndViewsIndependent() {
        var g = new RingGeometry(256, 16384);
        var eye = new Vec3(0, 64, 0);
        var a = new Vec3(0, 64, 64);
        var b = new Vec3(0, 64, -64);
        var hide = page(g, new Vec3[]{a, a, a}, 0);
        var show = page(g, new Vec3[]{b, b, b}, 0);
        var keys = new RingSurfacePageKey[197];
        java.util.Arrays.fill(keys, show);
        var expected = new BitSet();
        for (int i : new int[]{1, 63, 64, 95, 128, 196}) {
            keys[i] = hide;
            expected.set(i);
        }
        var normal = RingSurfacePageBounds.behindEye(keys, new Matrix4f(), g, eye, 320, true);
        var reverse = RingSurfacePageBounds.behindEye(keys, new Matrix4f().rotateY((float) Math.PI),
                g, eye, 320, true);
        assertEquals(expected, normal);
        expected.flip(0, keys.length);
        assertEquals(expected, reverse);
    }

    @Test void indexedRunsIncludeSharedSlotsAndKeepTheLastShortRun() {
        int page = RingSurfacePageIndices.PAGE_VERTICES, group = RingSurfacePageBounds.GROUP;
        assertEquals(0, page % group);
        assertEquals(0, group % 3);
        int vertices = page + 6, unique = 65535;
        var data = ByteBuffer.allocate(8 + vertices * 24).order(ByteOrder.nativeOrder()).position(8);
        var g = new RingGeometry(256, 16384);
        // Visible slot zero is reused by one triangle in the third run.
        // Slot 65534 must be read as an unsigned index.
        for (int i = 0; i < unique; i++) {
            data.putFloat(0).putFloat((float)-g.radius()).putFloat(i == 0 ? -64 : 64);
            data.position(data.position() + 12);
        }
        for (int i = 0; i < page; i++) {
            boolean visible = i < group || i >= 2 * group && i < 2 * group + 3;
            data.putShort((short) (visible ? 0 : unique - 1));
        }
        data.position(8 + page * 24);
        for (int i = 0; i < 6; i++) {
            data.putFloat(0).putFloat((float)-g.radius()).putFloat(64);
            data.position(data.position() + 12);
        }
        data.flip().position(8);
        var keys = RingSurfacePageKey.compute(data, vertices, new int[]{unique, 0});
        var expected = new BitSet();
        expected.set(1, page / group + 1);
        expected.clear(2);
        var hidden = RingSurfacePageBounds.behindEye(keys, new Matrix4f(), g, new Vec3(0, 64, 0), 320, true);
        assertEquals(expected, hidden);
        assertEquals(8, data.position());
        // Invalid indices must never make a later page inherit the wrong bit.
        data.putShort(8 + unique * 24, (short)-1);
        keys = RingSurfacePageKey.compute(data, vertices, new int[]{unique, 0});
        expected.clear(0, page / group);
        assertEquals(expected, RingSurfacePageBounds.behindEye(keys, new Matrix4f(), g,
                new Vec3(0, 64, 0), 320, false));
    }

    @Test void partialLayerRangesIssueExactlyTheVisibleTriangles() {
        int page = RingSurfacePageIndices.PAGE_VERTICES, group = RingSurfacePageBounds.GROUP;
        var random = new Random(1986);
        for (int trial = 0; trial < 120; trial++) {
            var mask = trial == 0 ? null : BitSet.valueOf(new long[]{random.nextLong()});
            int total = page * 3 + 6;
            int first = trial < 2 ? 0 : 3 * random.nextInt(total / 3);
            int end = trial < 2 ? total : first + 3 * random.nextInt((total - first) / 3 + 1);
            var expected = new BitSet();
            for (int v = first; v < end; v += 3) {
                if (mask == null || !mask.get(v / group)) expected.set(v / 3);
            }
            var drawn = new BitSet();
            int calls = 0;
            while (first < end) {
                first = RingSurfacePageBounds.nextVisible(mask, first);
                if (first >= end) break;
                int count = RingSurfacePageBounds.visibleCount(mask, first, end);
                assertTrue(count > 0 && count % 3 == 0 && first % 3 == 0);
                assertEquals(first / page, (first + count - 1) / page);
                drawn.set(first / 3, (first + count) / 3);
                first += count;
                calls++;
            }
            if (mask == null) assertEquals(4, calls);
            assertEquals(expected, drawn);
        }
    }

    @Test void crossingTheEyePlaneAtAnyLayerWeightRetainsThePage() {
        var g = new RingGeometry(256, 16384);
        var a = new Vec3(0, 80, 0);
        var key = page(g, new Vec3[]{a, a, a}, 40);
        var view = new Matrix4f().rotateX((float) Math.PI / 2);
        var eye = new Vec3(0, 60, 0);
        assertEquals(new BitSet(), RingSurfacePageBounds.behindEye(new RingSurfacePageKey[]{key}, view, g, eye, 320, true));
    }

    @Test void cullingContainsProjectedVerticesAcrossWrapRollAndBothHeightExtremes() {
        var random = new Random(1976);
        int hidden = 0;
        for (int size : new int[]{4096, 8192, 16384, 32768}) {
            var g = new RingGeometry(256, size);
            for (int i = 0; i < 512; i++) {
                double x = i % 4 == 0 ? -16.0 : random.nextDouble() * size;
                int drop = i % 2 == 0 ? 47 : 0;
                var points = new Vec3[12];
                for (int n = 0; n < points.length; n++) {
                    points[n] = new Vec3(x + n * 9.0, random.nextInt(-16, 320), random.nextDouble(-128, 128));
                }
                var key = page(g, points, drop);
                var view = new Matrix4f().rotateXYZ(random.nextFloat() * 6, random.nextFloat() * 6,
                        random.nextFloat() * 6).translate(1, -3, 5);
                var eye = new Vec3(random.nextDouble(-size, 2 * size), i % 5 == 0
                        ? g.physicalCenterY() : random.nextDouble(-64, 400), random.nextDouble(-192, 192));
                for (int chunks : new int[]{0, 1, 4, 8}) {
                    if (RingSurfacePageBounds.behindEye(new RingSurfacePageKey[]{key}, view, g, eye,
                            320, chunks != 0).isEmpty()) continue;
                    hidden++;
                    var correction = chunks == 0 ? null : RingNearbyProjection.create(g, eye.y, 320, chunks);
                    for (var point : points) for (double offset : new double[]{0, 0.43 * drop, drop}) {
                        var ground = point.add(0, -offset, 0);
                        var p = correction == null ? g.toCameraLocal(ground, eye) : correction.position(ground, eye);
                        assertTrue(p.x * view.m02() + p.y * view.m12() + p.z * view.m22() + view.m32() > 0);
                    }
                }
            }
        }
        assertTrue(hidden > 1500, "test must exercise page rejection");
    }
}
