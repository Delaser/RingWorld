package dev.ringworld.world;

import java.util.BitSet;
import java.util.Objects;
import net.minecraft.world.level.material.MapColor;

/**
 * Shared-vertex lattice for the atlas-backed complete-ring surface.
 *
 * <p>The mesh emits a triangle list. Repeated boundary vertices must come
 * from exactly one sampled lattice vertex. Independently sampling both sides
 * risks a visible crack when the final terrain-height mesh replaces
 * the progressive reference-height mesh. X remains periodic while Z has the
 * two finite width edges.</p>
 */
public final class RingSurfaceMesh {
    static final float MINIMUM_BRIDGE_TEXTURE_V = -1.0F;
    static final float MAXIMUM_BRIDGE_TEXTURE_V = 2.0F;
    static final float OUTER_BRIDGE_TEXTURE_V = -2.0F;
    static final float TOP_BRIDGE_TEXTURE_V = 3.0F;
    /** Small hidden overlap that prevents a projection/depth crack at each inner rim face. */
    static final double RIM_SURFACE_OVERLAP_BLOCKS = 0.5;

    private RingSurfaceMesh() { }

    /** Builds the bounded mesh lattice selected by the active render profile. */
    public static Mesh build(RingGeometry geometry, RingTerrainAtlas atlas,
                             boolean detailed, double referenceHeight) {
        return build(geometry, atlas, detailed, referenceHeight, referenceHeight, 1);
    }

    /** Builds the surface plus closed distant-rim geometry when the rim rises above it. */
    public static Mesh build(RingGeometry geometry, RingTerrainAtlas atlas,
                             boolean detailed, double referenceHeight,
                             double wallTopHeight, int rimThicknessBlocks) {
        return build(geometry, atlas, detailed, referenceHeight, wallTopHeight, rimThicknessBlocks,
                RingRenderProfile.create(geometry, 16.0, RingAtlasFidelity.forSampleStep(atlas.sampleStep())));
    }

    public static Mesh build(RingGeometry geometry, RingTerrainAtlas atlas,
                             boolean detailed, double referenceHeight,
                             double wallTopHeight, int rimThicknessBlocks, RingRenderProfile profile) {
        return build(geometry, atlas, detailed, referenceHeight, wallTopHeight,
                wallTopHeight > referenceHeight
                        ? (int)Math.ceil(wallTopHeight - RingDimensionReport.VANILLA_OVERWORLD_BOTTOM_Y) : 0,
                RingWallStyle.custom(rimThicknessBlocks, RingWallStyle.LEGACY.palette(),
                        RingWallStyle.LEGACY.pattern(), 0), 0L, profile);
    }

    /** All wall inputs are captured with the Atlas snapshot before worker submission. */
    public static Mesh build(RingGeometry geometry, RingTerrainAtlas atlas,
                             boolean detailed, double referenceHeight, double wallTopHeight,
                             int wallHeightBlocks, RingWallStyle style, long seed, RingRenderProfile profile) {
        return build(geometry, atlas, detailed, referenceHeight, wallTopHeight, wallHeightBlocks,
                style, seed, profile, false);
    }

    public static Mesh build(RingGeometry geometry, RingTerrainAtlas atlas,
                             boolean detailed, double referenceHeight, double wallTopHeight,
                             int wallHeightBlocks, RingWallStyle style, long seed, RingRenderProfile profile,
                             boolean splitDetail) {
        return build(geometry, atlas, detailed, referenceHeight, wallTopHeight, wallHeightBlocks,
                style, seed, profile, splitDetail, null);
    }

    static int wallVerticesPerSegment(RingWallStyle style) {
        // Four vertical faces, a crest on either side and two terrain edges.
        return 36 + 12 * Math.min(4, style.thicknessBlocks());
    }

    /** A patch may leave entire displayed pages in place. */
    public static Mesh build(RingGeometry geometry, RingTerrainAtlas atlas,
                             boolean detailed, double referenceHeight, double wallTopHeight,
                             int wallHeightBlocks, RingWallStyle style, long seed, RingRenderProfile profile,
                             boolean splitDetail, RingSurfacePatch.Input input) {
        Objects.requireNonNull(geometry, "geometry");
        Objects.requireNonNull(atlas, "atlas");
        if (!geometry.equals(atlas.geometry())) {
            throw new IllegalArgumentException("atlas geometry does not match surface mesh geometry");
        }
        if (!Double.isFinite(referenceHeight)) {
            throw new IllegalArgumentException("reference height must be finite");
        }
        if (!Double.isFinite(wallTopHeight)) {
            throw new IllegalArgumentException("wall top height must be finite");
        }
        if (wallHeightBlocks < 0) throw new IllegalArgumentException("wall height must be non-negative");
        RingCloudBounds innerFaces = RingCloudBounds.betweenInnerRimFaces(
                geometry, style.thicknessBlocks());

        int segments = Math.min(atlas.columns(), profile.circumferenceSegments());
        int bands = Math.min(atlas.rows(), profile.widthBands());
        return new Mesh(geometry, atlas, detailed, referenceHeight, wallTopHeight,
                innerFaces, segments, bands, wallHeightBlocks, style, seed, splitDetail, input);
    }

    /** A consumer of the exact float vertex values written to the GPU buffer. */
    @FunctionalInterface
    public interface VertexConsumer {
        void vertex(float x, float y, float z, float u, float v);
        default void sideColor(int rgb) { }
    }

    /** Immutable, shared-vertex mesh data; triangles are emitted without indices. */
    public static final class Mesh {
        private final int segments;
        private final int bands;
        private final int columns;
        private final float[] positionsX;
        private final float[] positionsY;
        private final float[] positionsZ;
        private final float[] textureU;
        private final float[] textureV;
        private final float[] heights;
        private final float[] upperU;
        private final float[] upperV;
        private final int[] upperSideColor;
        private final BitSet dryQuads = new BitSet();
        private final BitSet waterQuads = new BitSet();
        private final BitSet alternateDiagonal = new BitSet();
        private final double steepHeightThreshold;
        private final RingGeometry geometry;
        private final boolean bridgeRims;
        private final float[] minimumRimBottom;
        private final float[] maximumRimBottom;
        private final float wallBottomY;
        private final int capBands;
        private final float[][] wallTops;
        private final int[] edgeColors;
        private final Layers layers;
        private final RingSurfacePatch patch;
        private final int wallStride;
        private final int[] columnSlots;
        private final int interiorColumns;
        private final double[] sine;
        private final double[] cosine;
        private final float bridgeMinimumZ;
        private final float bridgeMaximumZ;
        private final float outerMinimumZ;
        private final float outerMaximumZ;

        private Mesh(RingGeometry geometry, RingTerrainAtlas atlas, boolean detailed,
                     double referenceHeight, double wallTopHeight,
                     RingCloudBounds innerFaces, int segments, int bands,
                     int wallHeightBlocks, RingWallStyle style, long seed, boolean splitDetail,
                     RingSurfacePatch.Input input) {
            RingSurfacePatch patch = RingSurfacePatch.plan(input, atlas, segments, bands, detailed,
                    splitDetail, referenceHeight, wallTopHeight, wallHeightBlocks, style, seed);
            this.geometry = geometry;
            this.segments = segments;
            this.bands = bands;
            // Rims are vertical structures, while the terrain Atlas stores one
            // exposed top sample per cell. Stretching the detailed terrain mesh
            // through those high rim samples produces a broad ramp once the
            // Atlas completes. Keep the style-derived closed rim at every Atlas
            // stage and terminate terrain at its inner faces instead.
            bridgeRims = wallHeightBlocks > 0;
            wallStride = wallVerticesPerSegment(style);
            minimumRimBottom = new float[segments + 1];
            maximumRimBottom = new float[segments + 1];
            // The nominal top is the alignment plane. The saved height controls
            // downward extent; terrain elevation never changes that depth.
            this.wallBottomY = (float)(wallTopHeight - wallHeightBlocks);
            // A bounded cross-depth height field closes the broken crest. Decay
            // belongs to geometry rather than transparent holes in flat curtains.
            capBands = Math.min(4, style.thicknessBlocks());
            wallTops = new float[capBands + 1][segments + 1];
            if (bridgeRims) for (int segment = 0; segment <= segments; segment++) {
                if (patch.skipsCrest(segment, segments, wallStride)) continue;
                int x = segment == segments ? 0
                        : (int)((long)segment * geometry.circumferenceBlocks() / segments);
                for (int depthBand = 0; depthBand <= capBands; depthBand++) {
                    int depth = Math.min(style.thicknessBlocks() - 1,
                            depthBand * style.thicknessBlocks() / capBands);
                    wallTops[depthBand][segment] = Math.max(wallBottomY,
                            (float)wallTopHeight - RingWallPattern.topCollapseDepth(
                                    style, x, depth, geometry.circumferenceBlocks(), seed));
                }
            }
            bridgeMinimumZ = (float)innerFaces.minimumZ();
            bridgeMaximumZ = (float)innerFaces.maximumZ();
            outerMinimumZ = (float)geometry.minWidthZ();
            outerMaximumZ = (float)geometry.maxWidthZ() + 1.0F;
            this.columns = Math.addExact(segments, 1);
            int rows = Math.addExact(bands, 1);
            int visible = 0;
            if (patch.skippedPages() == 0) {
                columnSlots = null;
                visible = columns;
            } else {
                columnSlots = new int[columns];
                for (int x = 0; x < columns; x++) {
                    columnSlots[x] = patch.skipsInterior(x, segments) ? -1 : visible++;
                }
            }
            // Keep both complete rim rows. Sparse patches need positions,
            // heights and upper materials only for the remaining columns.
            interiorColumns = visible;
            int vertices = 2 * columns + (bands - 1) * visible;
            this.positionsX = new float[vertices];
            this.positionsY = new float[vertices];
            this.positionsZ = new float[rows];
            this.textureU = new float[columns];
            this.textureV = new float[rows];
            this.heights = new float[vertices];
            this.upperU = new float[vertices];
            this.upperV = new float[vertices];
            this.upperSideColor = new int[vertices];
            this.edgeColors = new int[2 * columns];
            java.util.Arrays.fill(upperSideColor, -1);
            this.steepHeightThreshold = Math.max(3.0, Math.max(
                    (double)geometry.circumferenceBlocks() / segments,
                    (innerFaces.maximumZ() - innerFaces.minimumZ()) / bands));

            sine = new double[columns];
            cosine = new double[columns];
            double[] sampleX = new double[columns];
            for (int segment = 0; segment <= segments; segment++) {
                double canonicalX = (double)segment * geometry.circumferenceBlocks() / segments;
                // Close the X seam exactly. U still runs all the way to one.
                double angle = segment == segments ? 0.0
                        : Math.PI * 2.0 * canonicalX / geometry.circumferenceBlocks();
                sine[segment] = Math.sin(angle);
                cosine[segment] = Math.cos(angle);
                textureU[segment] = (float)(canonicalX / geometry.circumferenceBlocks());
                sampleX[segment] = atlas.sampleCoordinate(geometry.wrapX(canonicalX));
            }
            double minZ = bridgeRims ? innerFaces.minimumZ() - RIM_SURFACE_OVERLAP_BLOCKS : geometry.minWidthZ();
            double maxZ = bridgeRims ? innerFaces.maximumZ() + RIM_SURFACE_OVERLAP_BLOCKS : geometry.maxWidthZ();
            boolean split = detailed && splitDetail && atlas.sampleStep() <= RingLodQuality.MEDIUM.sampleStep();
            int prefix = patch.layerPrefix();
            RingSurfaceLayerGrid grid = split && atlas.sampleStep() == 1
                    ? new RingSurfaceLayerGrid(geometry, segments, bands, minZ, maxZ,
                            bridgeRims ? innerFaces.minimumZ() : minZ,
                            bridgeRims ? innerFaces.maximumZ() : maxZ,
                            columnSlots, prefix)
                    : null;
            layers = split ? new Layers(atlas, grid, patch, prefix) : null;
            // The one-cell inset keeps the bilinear footprint clear of the vertical rim.
            double sampleMin = bridgeRims
                    ? Math.min(innerFaces.maximumZ(), innerFaces.minimumZ() + atlas.sampleStep()) : minZ;
            double sampleMax = bridgeRims
                    ? Math.max(innerFaces.minimumZ(), innerFaces.maximumZ() - atlas.sampleStep()) : maxZ;
            for (int band = 0; band <= bands; band++) {
                double z = minZ + (double)band * (maxZ - minZ) / bands;
                double sampleZ = Math.max(sampleMin, Math.min(sampleMax, z));
                double az = atlas.sampleCoordinate(sampleZ - geometry.minWidthZ());
                float v = (float)((sampleZ - geometry.minWidthZ()) / geometry.widthBlocks());
                positionsZ[band] = (float)z;
                textureV[band] = v;
                boolean rim = band == 0 || band == bands;
                for (int segment = 0; segment <= segments; segment++) {
                    int point = band * columns + segment;
                    int edge = !rim ? -1 : band == 0 ? segment : columns + segment;
                    double ax = sampleX[segment];
                    // Rims and crowns are planned independently. Shared page
                    // boundaries are needed by either adjacent ground segment.
                    if (!rim && layers != null && grid == null
                            && (layers.emitColumns > 0 || columnSlots == null || columnSlots[segment] >= 0)) {
                        int col = (int)Math.round(ax), row = (int)Math.round(az);
                        int span = atlas.cellLayer(col, row);
                        if (span != 0) layers.set(point, span, atlas.cellHeight(col, row), atlas.cellColor(col, row));
                    }
                    if (!rim && columnSlots != null && columnSlots[segment] < 0) continue;
                    int i = index(segment, band);
                    upperU[i] = textureU[segment];
                    upperV[i] = v;
                    double y = detailed ? sampleHeight(atlas, i, edge, ax, az) : referenceHeight;
                    if (rim) {
                        if (!detailed || edgeColors[edge] == -1) {
                            double x = (double)segment * geometry.circumferenceBlocks() / segments;
                            edgeColors[edge] = atlas.sample(x, sampleZ).color();
                        }
                        float[] bottom = band == 0 ? minimumRimBottom : maximumRimBottom;
                        bottom[segment] = (float)(Math.min(referenceHeight, y) - 2.0);
                    }
                    double radius = geometry.physicalRadiusAt(y);
                    positionsX[i] = (float)(radius * sine[segment]);
                    positionsY[i] = (float)(-radius * cosine[segment]);
                    heights[i] = (float)y;
                }
            }
            if (layers != null) layers.classify();
            this.patch = layers == null ? patch : patch.withLayers(layers.offsets, input);
            if (detailed) {
                classifyFootprints(atlas, splitDetail && atlas.sampleStep() == RingLodQuality.MEDIUM.sampleStep());
            }
        }

        // Height and the steep-face owner use the same four Atlas cells. Preserve
        // the sampler's accumulation order and skip tiny weights only for ownership.
        private double sampleHeight(RingTerrainAtlas atlas, int i, int edge, double ax, double az) {
            int x0 = (int)Math.floor(ax), z0 = (int)Math.floor(az);
            double fx = ax - x0, fz = az - z0;
            double total = 0.0, sum = 0.0;
            int highest = Integer.MIN_VALUE, highCol = -1, highRow = -1;
            for (int dz = 0; dz < 2; dz++) {
                int row = Math.max(0, Math.min(atlas.rows() - 1, z0 + dz));
                double wz = dz == 0 ? 1.0 - fz : fz;
                for (int dx = 0; dx < 2; dx++) {
                    double weight = (dx == 0 ? 1.0 - fx : fx) * wz;
                    int col = atlas.wrapColumn(x0 + dx);
                    if (weight <= 0.0 || (!atlas.isComplete() && !atlas.hasCell(col, row))) continue;
                    int height = atlas.cellHeight(col, row);
                    sum += height * weight;
                    total += weight;
                    if (weight > 0.0001 && height > highest) {
                        highest = height;
                        highCol = col;
                        highRow = row;
                    }
                }
            }
            if (highCol >= 0) {
                upperU[i] = (highCol + (float)atlas.sampleCenterInCells()) / atlas.columns();
                upperV[i] = (highRow + (float)atlas.sampleCenterInCells()) / atlas.rows();
                int side = atlas.cellSideColor(highCol, highRow);
                if (edge >= 0) edgeColors[edge] = side;
                upperSideColor[i] = side == atlas.cellColor(highCol, highRow) ? -1 : side;
            } else if (edge >= 0) {
                edgeColors[edge] = -1;
            }
            return total > 0.0 ? sum / total : RingGeometry.SURFACE_Y;
        }

        private void classifyFootprints(RingTerrainAtlas atlas, boolean mediumDetail) {
            boolean fit = layers != null && atlas.isComplete();
            // A whole Large longitude touches hundreds of separate row pages. Finish
            // neighbouring cells while the same height and material rows are hot.
            for (int row = 0; row < bands; row += 4) {
                classifyRows(atlas, mediumDetail, fit, row, Math.min(row + 4, bands));
            }
        }

        private void classifyRows(RingTerrainAtlas atlas, boolean mediumDetail, boolean fit,
                                  int startBand, int endBand) {
            for (int segment = 0; segment < segments; segment++) {
                if (patch.skipsSegment(segment)) continue;
                // Inspect the entire footprint including its bilinear texture neighbours, across the X seam.
                int left = (int)Math.floor((double)segment * atlas.columns() / segments - atlas.sampleCenterInCells());
                int right = (int)Math.ceil((double)(segment + 1) * atlas.columns() / segments - atlas.sampleCenterInCells());
                for (int band = startBand; band < endBand; band++) {
                    int a = index(segment, band), b = a + 1;
                    int d = index(segment, band + 1), c = d + 1;
                    float min = Math.min(Math.min(heights[a], heights[b]), Math.min(heights[c], heights[d]));
                    float max = Math.max(Math.max(heights[a], heights[b]), Math.max(heights[c], heights[d]));
                    boolean flat = max == min;
                    boolean steep = max - min >= steepHeightThreshold;
                    boolean candidate = fit && steep && band > 0 && band + 1 < bands
                            && Math.abs((heights[a] + heights[c]) - (heights[b] + heights[d])) >= 1.0F
                            && !hasLayer(segment, band);
                    if (!flat && !(mediumDetail && steep) && !candidate) continue;
                    int first = Math.max(0, (int)Math.floor(textureV[band] * atlas.rows() - atlas.sampleCenterInCells()));
                    int last = Math.min(atlas.rows() - 1, (int)Math.ceil(textureV[band + 1] * atlas.rows() - atlas.sampleCenterInCells()));
                    int quad = band + segment * bands;
                    if (flat) {
                        if (waterFootprint(atlas, left, right, first, last)) waterQuads.set(quad);
                    } else {
                        if (mediumDetail) {
                            if (!dryFootprint(atlas, left, right, first, last)) continue;
                            dryQuads.set(quad);
                        }
                        if (candidate && preferOtherDiagonal(atlas, segment, band, left, right, first, last,
                                heights[a], heights[b], heights[c], heights[d])) alternateDiagonal.set(quad);
                    }
                }
            }
        }

        // Fit the two possible triangles to the captured columns in unrolled ring space.
        // A shared edge is identical for both choices. Only interior samples vote, and
        // ties keep the old split. No camera dependence or neighbouring page state.
        private boolean preferOtherDiagonal(RingTerrainAtlas atlas, int segment, int band,
                                            int left, int right, int first, int last,
                                            double a, double b, double c, double d) {
            double x0 = (double)segment * atlas.columns() / segments - atlas.sampleCenterInCells();
            double z0 = (double)textureV[band] * atlas.rows() - atlas.sampleCenterInCells();
            double dz = ((double)textureV[band + 1] - textureV[band]) * atlas.rows();
            if (dz <= 0.0) return false;
            double twist = (a + c) - (b + d);
            double gain = 0.0;
            for (int row = first; row <= last; row++) {
                double v = (row - z0) / dz;
                for (int col = left; col <= right; col++) {
                    int height = atlas.fitHeight(col, row);
                    if (height == Integer.MIN_VALUE) return false;
                    double u = (col - x0) * segments / atlas.columns();
                    if (u <= 0 || u >= 1 || v <= 0 || v >= 1) continue;
                    double plane = a + u * (b - a) + v * (d - a) - height;
                    double ac = plane + twist * Math.min(u, v);
                    double bd = plane + twist * Math.max(0.0, u + v - 1.0);
                    gain += ac * ac - bd * bd;
                }
            }
            return gain > 1.0e-6;
        }

        private static boolean waterFootprint(RingTerrainAtlas atlas, int left, int right, int first, int last) {
            for (int row = first; row <= last; row++) {
                for (int col = left; col <= right; col++) {
                    if (atlas.cellWaterCoverage(col, row) != 15) return false;
                }
            }
            return true;
        }

        private static boolean dryFootprint(RingTerrainAtlas atlas, int left, int right, int first, int last) {
            for (int row = first; row <= last; row++) {
                for (int col = left; col <= right; col++) {
                    if (atlas.shorelineCell(atlas.wrapColumn(col), row)) return false;
                }
            }
            return true;
        }

        public int segments() { return segments; }
        public int bands() { return bands; }
        public RingSurfacePatch patch() { return patch; }

        /** Compact upload length. Layer offsets still address the full draw. */
        public int packedVertexCount() { return vertexCount() - patch.skippedVertices(); }

        public int vertexCount() {
            int surface = Math.multiplyExact(Math.multiplyExact(segments, bands), 6);
            if (layers != null) surface = Math.addExact(surface, layers.faces * 6);
            return bridgeRims ? Math.addExact(surface, Math.multiplyExact(segments, wallStride)) : surface;
        }

        public int[] layerOffsets() {
            return layers == null || layers.faces == 0 ? null : layers.offsets;
        }

        /** Emits consistently wound triangles, excluding any retained whole pages. */
        public void emitTriangles(VertexConsumer consumer) {
            Objects.requireNonNull(consumer, "consumer");
            for (int segment = 0; segment < segments; segment++) {
                if (patch.skipsSegment(segment)) continue;
                for (int band = 0; band < bands; band++) {
                    int a = index(segment, band), b = a + 1;
                    int d = index(segment, band + 1), c = d + 1;
                    boolean dry = dryQuads.get(segment * bands + band);
                    float tag = surfaceTag(segment, band);
                    if (alternateDiagonal.get(segment * bands + band)) {
                        int first = triangleColorIndex(a, b, d, dry);
                        int second = triangleColorIndex(b, c, d, dry);
                        emitVertex(consumer, a, segment, band, first, tag);
                        emitVertex(consumer, b, segment + 1, band, first, tag);
                        emitVertex(consumer, d, segment, band + 1, first, tag);
                        emitVertex(consumer, b, segment + 1, band, second, tag);
                        emitVertex(consumer, c, segment + 1, band + 1, second, tag);
                        emitVertex(consumer, d, segment, band + 1, second, tag);
                        continue;
                    }
                    // Keep the logical grid coordinates alongside compact array slots.
                    // Both triangles can use them directly, including at a page edge.
                    int first = triangleColorIndex(a, b, c, dry);
                    int second = triangleColorIndex(a, c, d, dry);
                    if (first < 0 && second < 0 && !hasLayer(segment, band)) {
                        emitTexturedQuad(consumer, a, b, c, d, segment, band, tag);
                        continue;
                    }
                    emitVertex(consumer, a, segment, band, first, tag);
                    emitVertex(consumer, b, segment + 1, band, first, tag);
                    emitVertex(consumer, c, segment + 1, band + 1, first, tag);
                    emitVertex(consumer, a, segment, band, second, tag);
                    emitVertex(consumer, c, segment + 1, band + 1, second, tag);
                    emitVertex(consumer, d, segment, band + 1, second, tag);
                }
            }
            consumer.sideColor(-1);
            if (bridgeRims) {
                int ground = segments * bands * 6;
                for (int segment = 0; segment < segments; segment++) {
                    var rim = patch.rangeConsumer(consumer, ground + segment * wallStride, wallStride);
                    if (rim == null) continue;
                    emitVerticalBridgeQuad(rim, segment, bridgeMinimumZ,
                            MINIMUM_BRIDGE_TEXTURE_V, false);
                    emitVerticalBridgeQuad(rim, segment, bridgeMaximumZ,
                            MAXIMUM_BRIDGE_TEXTURE_V, false);
                    emitVerticalBridgeQuad(rim, segment, outerMinimumZ,
                            OUTER_BRIDGE_TEXTURE_V, true);
                    emitVerticalBridgeQuad(rim, segment, outerMaximumZ,
                            OUTER_BRIDGE_TEXTURE_V, true);
                    for (int depth = 0; depth < capBands; depth++) {
                        emitTopBridgeQuad(rim, segment, depth, outerMinimumZ, bridgeMinimumZ);
                        emitTopBridgeQuad(rim, segment, depth, outerMaximumZ, bridgeMaximumZ);
                    }
                    emitTerrainEdge(rim, segment, 0);
                    emitTerrainEdge(rim, segment, bands);
                    consumer.sideColor(-1);
                }
            }
            if (layers != null) layers.emit(consumer);
        }

        private void emitVerticalBridgeQuad(VertexConsumer consumer, int segment, float z, float v,
                                            boolean outer) {
            float u0 = (float)segment / segments;
            float u1 = (float)(segment + 1) / segments;
            float[] bottom = z < 0 ? minimumRimBottom : maximumRimBottom;
            float[] top = wallTops[outer ? 0 : capBands];
            float y0 = outer ? wallBottomY : Math.min(bottom[segment], top[segment]);
            float y1 = outer ? wallBottomY : Math.min(bottom[segment + 1], top[segment + 1]);
            emitBridgeVertex(consumer, segment, y0, z, u0, v);
            emitBridgeVertex(consumer, segment + 1, y1, z, u1, v);
            emitBridgeVertex(consumer, segment + 1, top[segment + 1], z, u1, v);
            emitBridgeVertex(consumer, segment, y0, z, u0, v);
            emitBridgeVertex(consumer, segment + 1, top[segment + 1], z, u1, v);
            emitBridgeVertex(consumer, segment, top[segment], z, u0, v);
        }

        private void emitTopBridgeQuad(VertexConsumer consumer, int segment, int depth,
                                       float outerZ, float innerZ) {
            float z0 = outerZ + (innerZ - outerZ) * depth / capBands;
            float z1 = outerZ + (innerZ - outerZ) * (depth + 1) / capBands;
            float u0 = (float)segment / segments, u1 = (float)(segment + 1) / segments;
            emitBridgeVertex(consumer, segment, wallTops[depth][segment], z0, u0, TOP_BRIDGE_TEXTURE_V);
            emitBridgeVertex(consumer, segment + 1, wallTops[depth][segment + 1], z0, u1, TOP_BRIDGE_TEXTURE_V);
            emitBridgeVertex(consumer, segment + 1, wallTops[depth + 1][segment + 1], z1, u1, TOP_BRIDGE_TEXTURE_V);
            emitBridgeVertex(consumer, segment, wallTops[depth][segment], z0, u0, TOP_BRIDGE_TEXTURE_V);
            emitBridgeVertex(consumer, segment + 1, wallTops[depth + 1][segment + 1], z1, u1, TOP_BRIDGE_TEXTURE_V);
            emitBridgeVertex(consumer, segment, wallTops[depth + 1][segment], z1, u0, TOP_BRIDGE_TEXTURE_V);
        }

        private float lowestCrest(int segment) {
            float lowest = wallTops[0][segment];
            for (int depth = 1; depth <= capBands; depth++) lowest = Math.min(lowest, wallTops[depth][segment]);
            return lowest;
        }

        private void emitTerrainEdge(VertexConsumer consumer, int segment, int band) {
            int a = index(segment, band), b = index(segment + 1, band);
            int color = heights[a] >= heights[b] ? a : b;
            consumer.sideColor(edgeColors[(band == 0 ? 0 : columns) + color % columns]);
            float u = upperU[color] + 2.0F, v = upperV[color];
            // Share the exact top lattice. The lower edge is hidden inside the
            // crest, including decay, so mountains cannot leave an open sky slit.
            float y0 = Math.min(heights[a], lowestCrest(segment) - 2.0F);
            float y1 = Math.min(heights[b], lowestCrest(segment + 1) - 2.0F);
            float z = positionsZ[band];
            consumer.vertex(positionsX[a], positionsY[a], z, u, v);
            consumer.vertex(positionsX[b], positionsY[b], z, u, v);
            emitBridgeVertex(consumer, segment + 1, y1, z, u, v);
            consumer.vertex(positionsX[a], positionsY[a], z, u, v);
            emitBridgeVertex(consumer, segment + 1, y1, z, u, v);
            emitBridgeVertex(consumer, segment, y0, z, u, v);
        }

        private void emitBridgeVertex(VertexConsumer consumer, int segment, float y, float z,
                                      float u, float v) {
            double radius = geometry.physicalRadiusAt(y);
            consumer.vertex((float)(radius * sine[segment]), (float)(-radius * cosine[segment]),
                    z, u, v);
        }

        /**
         * Returns one emitted triangle-list vertex for focused continuity
         * tests. Clockwise lattice corners A, B, C, D start at north-west.
         * Triangles are ABC/ACD or ABD/BCD according to the terrain fit.
         */
        public Vertex triangleVertex(int segment, int band, int vertex) {
            if (segment < 0 || segment >= segments || band < 0 || band >= bands) {
                throw new IndexOutOfBoundsException("mesh cell outside surface lattice");
            }
            if (patch.skipsSegment(segment)) throw new IllegalStateException("ground page retained on GPU");
            if (vertex < 0 || vertex >= 6) {
                throw new IndexOutOfBoundsException("triangle vertex must be in [0, 6)");
            }
            int a = index(segment, band), b = index(segment + 1, band);
            int c = index(segment + 1, band + 1), d = index(segment, band + 1);
            boolean alternate = alternateDiagonal.get(segment * bands + band);
            int point = switch (vertex) {
                case 0 -> a;
                case 1 -> b;
                case 2 -> alternate ? d : c;
                case 3 -> alternate ? b : a;
                case 4 -> c;
                default -> d;
            };
            boolean dry = dryQuads.get(segment * bands + band);
            int color = vertex < 3 ? triangleColorIndex(a, b, alternate ? d : c, dry)
                    : triangleColorIndex(alternate ? b : a, c, d, dry);
            int x = point == b || point == c ? segment + 1 : segment;
            int z = point == c || point == d ? band + 1 : band;
            return new Vertex(positionsX[point], positionsY[point], positionsZ[z],
                    surfaceU(x, color, surfaceTag(segment, band)), surfaceV(layerPoint(x, z), z, color));
        }

        private float surfaceTag(int segment, int band) {
            return waterQuads.get(segment * bands + band) ? -1f : 0f;
        }

        // Every incident triangle carries the same floor, even when a steep
        // face uses a different texture coordinate from its neighbour.
        private float surfaceV(int point, int band, int color) {
            float v = color < 0 ? textureV[band] : upperV[color];
            if (layers == null || layers.spans[point] == 0) return v;
            return RingLayerBand.groundV(layers.floor(point), v);
        }

        private float surfaceU(int segment, int color, float tag) {
            float u = color < 0 ? textureU[segment] : upperU[color] + (upperSideColor[color] < 0 ? 0 : 2);
            return tag < 0f ? tag - u : tag + u;
        }

        private int triangleColorIndex(int a, int b, int c, boolean dry) {
            int highest = heights[a] >= heights[b] ? a : b;
            if (heights[c] > heights[highest]) highest = c;
            if (dry && upperSideColor[highest] < 0) return -1;
            float lowest = Math.min(heights[a], Math.min(heights[b], heights[c]));
            return heights[highest] - lowest >= steepHeightThreshold ? highest : -1;
        }

        private int layerPoint(int x, int z) {
            if (layers == null || layers.grid == null) return z * columns + x;
            return layers.grid.groundRow[z] + layers.grid.groundX[x];
        }

        private boolean hasLayer(int x, int z) {
            if (layers == null) return false;
            return (layers.spans[layerPoint(x, z)] | layers.spans[layerPoint(x + 1, z)]
                    | layers.spans[layerPoint(x, z + 1)] | layers.spans[layerPoint(x + 1, z + 1)]) != 0;
        }

        /** Most quads use the lattice UVs and a single color on both triangles. */
        private void emitTexturedQuad(VertexConsumer out, int a, int b, int c, int d, int x, int z, float tag) {
            float u0 = surfaceU(x, -1, tag), u1 = surfaceU(x + 1, -1, tag);
            float v0 = textureV[z], v1 = textureV[z + 1];
            float z0 = positionsZ[z], z1 = positionsZ[z + 1];
            out.sideColor(-1);
            out.vertex(positionsX[a], positionsY[a], z0, u0, v0);
            out.vertex(positionsX[b], positionsY[b], z0, u1, v0);
            out.vertex(positionsX[c], positionsY[c], z1, u1, v1);
            out.vertex(positionsX[a], positionsY[a], z0, u0, v0);
            out.vertex(positionsX[c], positionsY[c], z1, u1, v1);
            out.vertex(positionsX[d], positionsY[d], z1, u0, v1);
        }

        private void emitVertex(VertexConsumer consumer, int point, int segment, int band, int color, float tag) {
            // Constant texel-centre UVs on a steep face take the upper sample's
            // colour down the face. Zero UV derivatives also avoid mip filtering
            // the lower sand/water back into that face. Gentle slopes retain UVs.
            int side = color < 0 ? -1 : upperSideColor[color];
            int lattice = layerPoint(segment, band);
            if (side < 0 && layers != null && layers.spans[lattice] != 0) {
                side = layers.spans[lattice] < 0 ? layers.rgb[lattice] : coveredFloorColor(layers.other(lattice));
            }
            consumer.sideColor(side);
            consumer.vertex(positionsX[point], positionsY[point], positionsZ[band],
                    surfaceU(segment, color, tag), surfaceV(lattice, band, color));
        }

        /** Medium samples at ground vertices. High owns an independent
         * two-block grid so adjacent vertices share the same upper interval. */
        private final class Layers {
            final RingSurfaceLayerGrid grid;
            final int segments, bands, columns;
            final short[] spans;
            final short[] stored;
            final int[] rgb;
            final BitSet caps = new BitSet();
            final int[] offsets;
            final boolean reuse;
            final int emitColumns;
            final double[] capSin, capCos;
            final float[] capU;
            int faces;

            Layers(RingTerrainAtlas atlas, RingSurfaceLayerGrid grid, RingSurfacePatch plan, int prefix) {
                this.grid = grid;
                segments = grid == null ? Mesh.this.segments : grid.segments;
                bands = grid == null ? Mesh.this.bands : grid.rows + 1;
                columns = grid == null ? Mesh.this.columns : grid.stride;
                int[] previous = plan.reusableOffsets();
                reuse = previous != null;
                offsets = reuse ? previous : new int[segments + 1];
                emitColumns = Math.min(segments, prefix);
                if (reuse) faces = (offsets[segments] - offsets[0]) / 6;
                // A mixed page still needs the first crowns and their
                // neighbours. A fully retained suffix needs no cap geometry.
                int edges = emitColumns > 0 ? emitColumns + 1 : 0;
                capSin = new double[edges];
                capCos = new double[edges];
                capU = new float[edges];
                for (int x = 0; x < edges; x++) {
                    double u = grid == null ? (x - 0.5) / segments : grid.edgeU(x);
                    capU[x] = (float)u;
                    capSin[x] = x == segments ? capSin[0] : Math.sin(u * 2 * Math.PI);
                    capCos[x] = x == segments ? capCos[0] : Math.cos(u * 2 * Math.PI);
                }
                int size = Math.multiplyExact(columns, bands + 1);
                spans = new short[size];
                stored = new short[size];
                rgb = new int[size];
                if (grid != null) {
                    for (int z = 1; z < bands; z++) {
                        int row = grid.sampleZ[z];
                        if (row < 0) continue;
                        for (int x = 0; x < columns; x++) {
                            int col = grid.sampleX[x];
                            int span = atlas.cellLayer(col, row);
                            if (span != 0) set(z * columns + x, span,
                                    atlas.cellHeight(col, row), atlas.cellColor(col, row));
                        }
                    }
                }
            }
            void set(int i, int span, int y, int color) {
                spans[i] = (short)span;
                stored[i] = (short)y;
                rgb[i] = color;
            }
            // A neighbouring crown screens the sky only where it actually
            // occupies the first four blocks above this face. A detached
            // platform higher up should not leave a dark outline below.
            private int screened(int neighbour, int y) {
                if (spans[neighbour] == 0) return 0;
                int highest = top(neighbour);
                return Math.max(0, Math.min(highest, y + 4)
                        - Math.max(highest - thickness(neighbour), y));
            }

            int top(int i) {
                int span = spans[i] & 65535;
                return stored[i] + ((span & 0x8000) == 0 ? 0 : thickness(i) + (span & 31));
            }
            int thickness(int i) { return ((spans[i] >>> 5) & 15) + 1; }
            int other(int i) {
                return MapColor.byId((spans[i] >>> 9) & 63).col;
            }
            int floor(int i) {
                return top(i) - thickness(i) - (spans[i] & 31);
            }
            void classify() {
                if (emitColumns == 0) return;
                int start = reuse ? offsets[0] : vertexCount();
                for (int x = 0; x < emitColumns; x++) {
                    if (!reuse) offsets[x] = start + faces * 6;
                    for (int z = 1; z < bands; z++) {
                        int i = z * columns + x;
                        if (spans[i] != 0) {
                            caps.set(x * bands + z);
                            if (!reuse) faces += cap(null, i);
                        }
                    }
                }
                if (!reuse) offsets[segments] = start + faces * 6;
            }

            // The samples describe occupied vertical intervals. Joining unequal
            // heights at a shared corner makes a ramp between independent trees.
            // Count and emit the same faces, with no overlapping internal walls.
            private int cap(VertexConsumer out, int a) {
                int b = a + 1, d = a + columns, c = d + 1;
                int west = grid == null ? segments - 1 : grid.west;
                int left = a % columns == 0 ? a + west : a - 1;
                int high = top(a), low = high - thickness(a);
                boolean deck = spans[a] < 0;
                if (out != null) {
                    if (deck) {
                        out.sideColor(other(a));
                    } else {
                        int shade = screened(left, high) + screened(b, high)
                                + screened(a - columns, high) + screened(d, high);
                        out.sideColor(RingSurfaceLod.applyTextureLuminance(rgb[a], 0.95 - shade * 0.028));
                    }
                    quad(out, a, b, c, d, high, high, deck, false, false);
                    // The exposed sides and base receive less sky than the
                    // top. Keep the saved material of elevated decks intact.
                    if (!deck) out.sideColor(RingSurfaceLod.applyTextureLuminance(rgb[a], 0.54));
                    quad(out, d, c, b, a, low, low, deck, true, true);
                }
                // The duplicated last X column is the canonical first sample.
                // Both rim rows always have zero spans.
                return 2 + side(out, a - columns, b, a, low, high, deck)
                        + side(out, b, c, b, low, high, deck)
                        + side(out, d, d, c, low, high, deck)
                        + side(out, left, a, d, low, high, deck);
            }

            private int side(VertexConsumer out, int neighbour, int a, int b, int low, int high, boolean deck) {
                if (spans[neighbour] != 0) {
                    int ceiling = top(neighbour);
                    int base = ceiling - thickness(neighbour);
                    if (base < high && ceiling > low) {
                        int count = 0;
                        if (ceiling < high) {
                            if (out != null) quad(out, a, b, b, a, high, ceiling, deck, false, true);
                            count++;
                        }
                        if (base > low) {
                            if (out != null) quad(out, a, b, b, a, base, low, deck, false, true);
                            count++;
                        }
                        return count;
                    }
                }
                if (out != null) quad(out, a, b, b, a, high, low, deck, false, true);
                return 1;
            }

            private void point(VertexConsumer out, int i, int y, boolean deck, boolean underside) {
                int column = i % columns;
                // The first and last Z rows are always clear. Each edge
                // therefore has a real preceding band, including the rims.
                int row = i / columns;
                float z = grid == null ? 0.5f * (positionsZ[row] + positionsZ[row - 1]) : grid.edgesZ[row];
                double radius = geometry.physicalRadiusAt(y);
                out.vertex((float)(radius * capSin[column]), (float)(-radius * capCos[column]), z,
                        RingLayerBand.CAP, RingLayerBand.capV(capU[column], deck, underside));
            }

            private void quad(VertexConsumer out, int a, int b, int c, int d, int high, int low,
                              boolean deck, boolean firstUnder, boolean lastUnder) {
                point(out, a, high, deck, firstUnder);
                point(out, b, high, deck, firstUnder);
                point(out, c, low, deck, lastUnder);
                point(out, a, high, deck, firstUnder);
                point(out, c, low, deck, lastUnder);
                point(out, d, low, deck, lastUnder);
            }

            void emit(VertexConsumer out) {
                for (int q = caps.nextSetBit(0); q >= 0; ) {
                    int x = q / bands;
                    var segment = patch.rangeConsumer(out, offsets[x], offsets[x + 1] - offsets[x]);
                    int end = (x + 1) * bands;
                    if (segment == null) {
                        // A retained run may have newly emitted neighbours on either side.
                        q = caps.nextSetBit(end);
                        continue;
                    }
                    do {
                        cap(segment, (q % bands) * columns + x);
                        q = caps.nextSetBit(q + 1);
                    } while (q >= 0 && q < end);
                }
            }
        }

        private int index(int segment, int band) {
            if (columnSlots == null) return band * columns + segment;
            if (band == 0) return segment;
            if (band == bands) return columns + segment;
            return 2 * columns + (band - 1) * interiorColumns + columnSlots[segment];
        }
    }

    // A concealed floor stores only a map palette index. Use vegetation
    // luminance and the deep-water fallback for those swatches. Decks,
    // captured floors and all sampled biome water retain their own RGB.
    private static final int COVERED_WATER = RingWaterColor.tint(
            RingSurfaceLod.applyTextureLuminance(0x3f76e4, 0.58), 1.0);
    static int coveredFloorColor(int rgb) {
        if (rgb == MapColor.WATER.col) return COVERED_WATER;
        return RingSurfaceLod.applyTextureLuminance(floorMapColor(rgb), 0.52);
    }

    static int floorMapColor(int rgb) {
        if (rgb == MapColor.WATER.col) return COVERED_WATER;
        if (rgb == MapColor.GRASS.col) return RingSurfaceLod.applyTextureLuminance(rgb, 147.0 / 255.0);
        if (rgb == MapColor.PLANT.col) return RingSurfaceLod.applyTextureLuminance(rgb, 144.0 / 255.0);
        return rgb;
    }

    /** Physical coordinates are shared; steep faces may select independent upper-sample UVs. */
    public record Vertex(float x, float y, float z, float u, float v) { }
}
