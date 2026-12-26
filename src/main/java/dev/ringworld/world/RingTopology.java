package dev.ringworld.world;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.AABB;

/**
 * Authoritative topology operations for the periodic circumference axis.
 *
 * <p>Canonical coordinates select the single stored copy of world data.
 * Chart coordinates are transient continuous client/query coordinates. Live
 * server entities remain canonical; a chart coordinate exists only to select
 * a nearby periodic image without a visual discontinuity.</p>
 */
public final class RingTopology {
    private final RingGeometry geometry;

    public RingTopology(RingGeometry geometry) {
        this.geometry = geometry;
    }

    public RingGeometry geometry() {
        return geometry;
    }

    public double canonicalX(double chartX) {
        return geometry.wrapX(chartX);
    }

    public int canonicalBlockX(int chartBlockX) {
        return RingBlockCoordinates.canonicalBlockX(chartBlockX, geometry);
    }

    public int canonicalChunkX(int chartChunkX) {
        return RingChunkCoordinates.wrapChunkX(chartChunkX, geometry);
    }

    public int canonicalSectionX(int chartSectionX) {
        return canonicalChunkX(chartSectionX);
    }

    public double imageNear(double canonicalOrChartX, double observerChartX) {
        return geometry.nearestImageX(canonicalOrChartX, observerChartX);
    }

    public int imageBlockNear(int canonicalBlockX, double observerChartX) {
        return RingBlockCoordinates.nearestImageBlockX(
                canonicalBlockX, observerChartX, geometry);
    }

    public int imageChunkNear(int canonicalChunkX, int observerChartChunkX) {
        return RingChunkCoordinates.nearestImageChunkX(canonicalChunkX, observerChartChunkX, geometry);
    }

    public double deltaX(double fromChartX, double toCanonicalOrChartX) {
        return geometry.shortestCircumferenceDelta(fromChartX, toCanonicalOrChartX);
    }

    public double squaredHorizontalDistance(double fromX, double fromZ, double toX, double toZ) {
        double dx = deltaX(fromX, toX);
        double dz = geometry.deltaZ(fromZ, toZ);
        return dx * dx + dz * dz;
    }

    /**
     * Splits a chart-space query box into canonical storage windows. The
     * offset translates positions returned from a window back into the
     * caller's chart. Boxes at least one circumference wide cover storage
     * once, preventing duplicate entity results.
     */
    public List<QueryWindow> canonicalWindows(AABB chartBox) {
        double circumference = geometry.circumferenceBlocks();
        if (chartBox.getXsize() >= circumference) {
            return List.of(new QueryWindow(
                    new AABB(0.0, chartBox.minY, chartBox.minZ,
                            circumference, chartBox.maxY, chartBox.maxZ),
                    Math.floor(chartBox.minX / circumference) * circumference));
        }

        long firstImage = floorImageIndex(chartBox.minX, circumference);
        long lastImage = floorImageIndex(Math.nextDown(chartBox.maxX), circumference);
        List<QueryWindow> result = new ArrayList<>((int) (lastImage - firstImage + 1));
        for (long image = firstImage; image <= lastImage; image++) {
            double offset = image * circumference;
            double minX = Math.max(chartBox.minX, offset) - offset;
            double maxX = Math.min(chartBox.maxX, offset + circumference) - offset;
            result.add(new QueryWindow(
                    new AABB(minX, chartBox.minY, chartBox.minZ,
                            maxX, chartBox.maxY, chartBox.maxZ),
                    offset));
        }
        return List.copyOf(result);
    }

    /** Vanilla searches two blocks beyond an entity query for overlapping section owners. */
    public static boolean needsEntityImages(AABB box, RingGeometry geometry) {
        return box.minX < 2.0 || box.maxX > geometry.circumferenceBlocks() - 2.0
                || (geometry.toroidal() && (box.minZ < 2.0 || box.maxZ > geometry.widthBlocks() - 2.0));
    }

    public List<AABB> entityQueryBoxes(AABB box) {
        if (!geometry.toroidal()) return xWindows(box);
        int width = geometry.widthBlocks();
        if (box.getZsize() >= width)
            return xWindows(new AABB(box.minX, box.minY, 0, box.maxX, box.maxY, width));
        double z = (box.minZ + box.maxZ) * 0.5;
        var rows = xWindows(box.move(0, 0, geometry.wrapZ(z) - z));
        var result = new ArrayList<AABB>();
        for (var row : rows) {
            result.add(row);
            if (row.minZ < 2) result.add(row.move(0, 0, width));
            if (row.maxZ > width - 2) result.add(row.move(0, 0, -width));
        }
        return result;
    }

    private List<AABB> xWindows(AABB box) {
        int circumference = geometry.circumferenceBlocks();
        if (box.getXsize() >= circumference) {
            return List.of(new AABB(0, box.minY, box.minZ, circumference, box.maxY, box.maxZ));
        }
        AABB base = canonicalBox(box);
        var boxes = new ArrayList<AABB>(3);
        boxes.add(base);
        if (base.minX < 2.0) boxes.add(base.move(circumference, 0, 0));
        if (base.maxX > circumference - 2.0) boxes.add(base.move(-circumference, 0, 0));
        return boxes;
    }

    /** The common case needs no copy. Keep exact half-period ties on the normal rounding path. */
    public static boolean isLocalBox(RingGeometry ring, AABB box, double x, double z) {
        return Math.abs((box.minX + box.maxX) * 0.5 - x) < ring.circumferenceBlocks() * 0.5
                && (!ring.toroidal() || Math.abs((box.minZ + box.maxZ) * 0.5 - z) < ring.widthBlocks() * 0.5);
    }

    public AABB projectBoxNear(AABB box, double x, double z) {
        if (isLocalBox(geometry, box, x, z)) return box;
        double cx = (box.minX + box.maxX) * 0.5;
        double cz = (box.minZ + box.maxZ) * 0.5;
        double dx = geometry.nearestImageX(cx, x) - cx;
        double dz = geometry.nearestImageZ(cz, z) - cz;
        return dx == 0.0 && dz == 0.0 ? box : box.move(dx, 0.0, dz);
    }

    /** Project only X when the caller has no Z reference. */
    public AABB projectBoxNear(AABB box, double x) {
        return projectBoxNear(box, x, (box.minZ + box.maxZ) * 0.5);
    }

    /** Move each bounded axis to its storage image. Large queries already span the entire axis. */
    public static AABB storageBox(RingGeometry ring, AABB box) {
        double x = (box.minX + box.maxX) * 0.5;
        double z = (box.minZ + box.maxZ) * 0.5;
        double dx = box.getXsize() < ring.circumferenceBlocks() ? ring.wrapX(x) - x : 0.0;
        double dz = ring.toroidal() && box.getZsize() < ring.widthBlocks() ? ring.wrapZ(z) - z : 0.0;
        return dx == 0.0 && dz == 0.0 ? box : box.move(dx, 0.0, dz);
    }

    public AABB canonicalBox(AABB chartBox) {
        return storageBox(geometry, chartBox);
    }

    private static long floorImageIndex(double x, double circumference) {
        return (long) Math.floor(x / circumference);
    }

    public record QueryWindow(AABB canonicalBox, double chartOffset) {
        public AABB toChart(AABB box) {
            return box.move(chartOffset, 0.0, 0.0);
        }
    }
}
