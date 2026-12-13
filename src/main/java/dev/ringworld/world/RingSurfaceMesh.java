package dev.ringworld.world;

import java.util.BitSet;
import java.util.Objects;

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

    /** Compatibility seam for callers without an explicit saved height and seed. */
    public static Mesh build(RingGeometry geometry, RingTerrainAtlas atlas, boolean detailed,
                             double referenceHeight, double wallTopHeight, RingWallStyle style) {
        return build(geometry, atlas, detailed, referenceHeight, wallTopHeight, style,
                RingRenderProfile.create(geometry, 16.0, RingAtlasFidelity.forSampleStep(atlas.sampleStep())));
    }
    public static Mesh build(RingGeometry geometry, RingTerrainAtlas atlas, boolean detailed,
                             double referenceHeight, double wallTopHeight, RingWallStyle style,
                             RingRenderProfile profile) {
        return build(geometry, atlas, detailed, referenceHeight, wallTopHeight,
                wallTopHeight > referenceHeight
                        ? (int)Math.ceil(wallTopHeight - RingDimensionReport.VANILLA_OVERWORLD_BOTTOM_Y) : 0,
                style, 0L, profile);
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
                             boolean mediumDetail) {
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
                innerFaces, segments, bands, wallHeightBlocks, style, seed, mediumDetail);
    }

    /** A consumer of the exact float vertex values written to the GPU buffer. */
    @FunctionalInterface
    public interface VertexConsumer {
        void vertex(float x, float y, float z, float u, float v);
        default void sideColor(int rgb) { }
        /** One-shot, visual-only relief below a narrow elevated feature. */
        default void underlayDrop(int blocks) { }
        /** Optional private-renderer input, emitted immediately before each physical vertex. */
        default void intrinsic(float x, float y, float z) { }
    }

    static int crestDrop(float top, float left, float right) {
        float rise = top - Math.max(left, right);
        if (rise < 16 || Math.abs(left - right) > 12) return 0;
        return Math.min(255, Math.round(rise));
    }

    // Bilinear sampling can spread a narrow crest over more than one vertex.
    // Probe matched floors up to four intervals apart, without using the
    // duplicated seam column as a sample or looking through a finite rim.
    static int underlayDrop(float[] y, int columns, int bands, int x, int z) {
        int i = z * columns + x;
        int n = columns - 1;
        int row = i - x;
        int drop = 0;
        int limit = Math.min(4, n - 1);
        for (int a = 1; a < limit; a++) {
            float left = y[row + (x < a ? x + n - a : x - a)];
            float near = z > a ? y[i - a * columns] : y[i];
            if (y[i] - Math.min(left, near) < 16) continue;
            for (int b = 1; b <= limit - a; b++) {
                float right = y[row + (x + b >= n ? x + b - n : x + b)];
                drop = Math.max(drop, crestDrop(y[i], left, right));
                if (z + b < bands) {
                    drop = Math.max(drop, crestDrop(y[i], near, y[i + b * columns]));
                }
            }
        }
        // Across a shoreline the two floors can legitimately disagree. Only
        // accept a short, nearly level ridge with steep sides on both banks.
        // Leave isolated peaks, gradual slopes and one-sided cliffs alone.
        if (drop == 0) {
            float top = y[i];
            int left = x == 0 ? i + n - 1 : i - 1;
            int right = x == n - 1 ? row : i + 1;
            if (Math.min(Math.abs(top - y[left]), Math.abs(top - y[right])) <= 4) {
                float near = y[i - columns], far = y[i + columns];
                if (z > 2 && Math.abs(near - top) <= 4) near = y[i - 2 * columns];
                if (z + 2 < bands && Math.abs(far - top) <= 4) far = y[i + 2 * columns];
                drop = ridgeDrop(top, near, far);
            }
            if (Math.min(Math.abs(top - y[i - columns]), Math.abs(top - y[i + columns])) <= 4) {
                float lo = y[left], hi = y[right];
                if (Math.abs(lo - top) <= 4) lo = y[row + (x + n - 2) % n];
                if (Math.abs(hi - top) <= 4) hi = y[row + (x + 2) % n];
                drop = Math.max(drop, ridgeDrop(top, lo, hi));
            }
        }
        return drop;
    }

    private static int ridgeDrop(float top, float lo, float hi) {
        float rise = top - Math.max(lo, hi);
        return rise >= 24 && Math.abs(lo - hi) <= 32 ? Math.min(255, Math.round(rise)) : 0;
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
        private final double steepHeightThreshold;
        private final RingGeometry geometry;
        private final boolean bridgeRims;
        private final float[] minimumRimBottom;
        private final float[] maximumRimBottom;
        private final RingWallStyle wallStyle;
        private final float wallBottomY;
        private final int capBands;
        private final float[][] wallTops;
        private final int[] edgeColors;
        private final Layers layers;
        private final double[] sine;
        private final double[] cosine;
        private final float bridgeMinimumZ;
        private final float bridgeMaximumZ;
        private final float outerMinimumZ;
        private final float outerMaximumZ;

        private Mesh(RingGeometry geometry, RingTerrainAtlas atlas, boolean detailed,
                     double referenceHeight, double wallTopHeight,
                     RingCloudBounds innerFaces, int segments, int bands,
                     int wallHeightBlocks, RingWallStyle style, long seed, boolean mediumDetail) {
            this.geometry = geometry;
            this.wallStyle = style;
            this.segments = segments;
            this.bands = bands;
            // Rims are vertical structures, while the terrain Atlas stores one
            // exposed top sample per cell. Stretching the detailed terrain mesh
            // through those high rim samples produces a broad ramp once the
            // Atlas completes. Keep the style-derived closed rim at every Atlas
            // stage and terminate terrain at its inner faces instead.
            bridgeRims = wallHeightBlocks > 0;
            minimumRimBottom = new float[segments + 1];
            maximumRimBottom = new float[segments + 1];
            // The nominal top is the alignment plane. The saved height controls
            // downward extent; terrain elevation never changes that depth.
            this.wallBottomY = (float)(wallTopHeight - wallHeightBlocks);
            // A bounded cross-depth height field closes the broken crest. Decay
            // belongs to geometry rather than transparent holes in flat curtains.
            capBands = Math.min(4, style.thicknessBlocks());
            wallTops = new float[capBands + 1][segments + 1];
            for (int depthBand = 0; depthBand <= capBands; depthBand++) {
                int depth = Math.min(style.thicknessBlocks() - 1,
                        depthBand * style.thicknessBlocks() / capBands);
                for (int segment = 0; segment <= segments; segment++) {
                    int x = segment == segments ? 0
                            : (int)((long)segment * geometry.circumferenceBlocks() / segments);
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
            int vertices = Math.multiplyExact(columns, rows);
            this.positionsX = new float[vertices];
            this.positionsY = new float[vertices];
            this.positionsZ = new float[vertices];
            this.textureU = new float[vertices];
            this.textureV = new float[vertices];
            this.heights = new float[vertices];
            this.upperU = new float[vertices];
            this.upperV = new float[vertices];
            this.upperSideColor = new int[vertices];
            this.edgeColors = new int[vertices];
            java.util.Arrays.fill(upperSideColor, -1);
            this.steepHeightThreshold = Math.max(3.0, Math.max(
                    (double)geometry.circumferenceBlocks() / segments,
                    (innerFaces.maximumZ() - innerFaces.minimumZ()) / bands));

            var surfaceSample = new RingTerrainAtlas.MutableSurfaceSample();
            sine = new double[columns];
            cosine = new double[columns];
            layers = detailed && mediumDetail && atlas.sampleStep() == RingLodQuality.MEDIUM.sampleStep()
                    ? new Layers(vertices) : null;
            for (int segment = 0; segment <= segments; segment++) {
                double canonicalX = (double)segment * geometry.circumferenceBlocks() / segments;
                // The final U remains one at the periodic seam, but its
                // physical position must be bit-identical to X=0. sin(2*pi)
                // is only approximately zero and used to leave a microscopic
                // open edge after float conversion.
                double angle = segment == segments ? 0.0
                        : Math.PI * 2.0 * canonicalX / geometry.circumferenceBlocks();
                sine[segment] = Math.sin(angle);
                cosine[segment] = Math.cos(angle);
                float u = (float)(canonicalX / geometry.circumferenceBlocks());
                for (int band = 0; band <= bands; band++) {
                    double surfaceMinimumZ = bridgeRims
                            ? innerFaces.minimumZ() - RIM_SURFACE_OVERLAP_BLOCKS
                            : geometry.minWidthZ();
                    double surfaceMaximumZ = bridgeRims
                            ? innerFaces.maximumZ() + RIM_SURFACE_OVERLAP_BLOCKS
                            : geometry.maxWidthZ();
                    double z = surfaceMinimumZ
                            + (double)band * (surfaceMaximumZ - surfaceMinimumZ) / bands;
                    // Sample at least one Atlas cell inside the playable band.
                    // This prevents the first terrain vertex/texel from
                    // bilinearly inheriting the adjacent wall-top sample.
                    double sampleMinimumZ = bridgeRims
                            ? Math.min(innerFaces.maximumZ(),
                                    innerFaces.minimumZ() + atlas.sampleStep())
                            : surfaceMinimumZ;
                    double sampleMaximumZ = bridgeRims
                            ? Math.max(innerFaces.minimumZ(),
                                    innerFaces.maximumZ() - atlas.sampleStep())
                            : surfaceMaximumZ;
                    double sampleZ = Math.max(sampleMinimumZ, Math.min(sampleMaximumZ, z));
                    atlas.sampleInto(canonicalX, sampleZ, surfaceSample);
                    double surfaceHeight = detailed ? surfaceSample.height() : referenceHeight;
                    if (band == 0) minimumRimBottom[segment] = (float)(Math.min(referenceHeight, surfaceHeight) - 2.0);
                    if (band == bands) maximumRimBottom[segment] = (float)(Math.min(referenceHeight, surfaceHeight) - 2.0);
                    double radius = geometry.physicalRadiusAt(surfaceHeight);
                    int index = index(segment, band);
                    positionsX[index] = (float)(radius * sine[segment]);
                    positionsY[index] = (float)(-radius * cosine[segment]);
                    positionsZ[index] = (float)z;
                    textureU[index] = u;
                    textureV[index] = (float)((sampleZ - geometry.minWidthZ())
                            / geometry.widthBlocks());
                    heights[index] = (float)surfaceHeight;
                    edgeColors[index] = surfaceSample.color();
                    if (layers != null && band > 0 && band < bands) {
                        int col = (int)Math.round(atlas.sampleCoordinate(geometry.wrapX(canonicalX)));
                        int row = (int)Math.round(atlas.sampleCoordinate(sampleZ - geometry.minWidthZ()));
                        int span = atlas.cellLayer(col, row);
                        if (span != 0) layers.set(index, span, atlas.cellHeight(col, row), atlas.cellColor(col, row));
                    }
                    upperU[index] = u;
                    upperV[index] = textureV[index];
                    if (detailed) {
                        double ax = atlas.sampleCoordinate(geometry.wrapX(canonicalX));
                        double az = atlas.sampleCoordinate(sampleZ - geometry.minWidthZ());
                        int x0 = (int)Math.floor(ax), z0 = (int)Math.floor(az);
                        int highest = Integer.MIN_VALUE;
                        for (int dz = 0; dz < 2; dz++) for (int dx = 0; dx < 2; dx++) {
                            double weight = (dx == 0 ? 1.0 - (ax - x0) : ax - x0)
                                    * (dz == 0 ? 1.0 - (az - z0) : az - z0);
                            int col = Math.floorMod(x0 + dx, atlas.columns());
                            int row = Math.max(0, Math.min(atlas.rows() - 1, z0 + dz));
                            if (weight <= 0.0001 || !atlas.hasCell(col, row)) continue;
                            int height = atlas.cellHeight(col, row);
                            if (height > highest) {
                                highest = height;
                                upperU[index] = (col + (float)atlas.sampleCenterInCells()) / atlas.columns();
                                upperV[index] = (row + (float)atlas.sampleCenterInCells()) / atlas.rows();
                                int side = atlas.cellSideColor(col, row);
                                edgeColors[index] = side;
                                upperSideColor[index] = side == atlas.cellColor(col, row) ? -1 : side;
                            }
                        }
                    }
                }
            }
            if (layers != null) {
                layers.classify();
                layers.findNarrowCrests();
            }
            if (detailed) {
                classifyFootprints(atlas, mediumDetail && atlas.sampleStep() == RingLodQuality.MEDIUM.sampleStep());
            }
        }

        private void classifyFootprints(RingTerrainAtlas atlas, boolean mediumDetail) {
            for (int segment = 0; segment < segments; segment++) {
                // Inspect the entire footprint including its bilinear texture neighbours, across the X seam.
                int left = (int)Math.floor((double)segment * atlas.columns() / segments - atlas.sampleCenterInCells());
                int right = (int)Math.ceil((double)(segment + 1) * atlas.columns() / segments - atlas.sampleCenterInCells());
                for (int band = 0; band < bands; band++) {
                    int a = index(segment, band), b = index(segment + 1, band);
                    int c = index(segment + 1, band + 1), d = index(segment, band + 1);
                    float min = Math.min(Math.min(heights[a], heights[b]), Math.min(heights[c], heights[d]));
                    float max = Math.max(Math.max(heights[a], heights[b]), Math.max(heights[c], heights[d]));
                    boolean flat = max == min;
                    if (!flat && !(mediumDetail && max - min >= steepHeightThreshold)) continue;
                    int first = Math.max(0, (int)Math.floor(textureV[a] * atlas.rows() - atlas.sampleCenterInCells()));
                    int last = Math.min(atlas.rows() - 1, (int)Math.ceil(textureV[d] * atlas.rows() - atlas.sampleCenterInCells()));
                    int quad = band + segment * bands;
                    if (flat) {
                        if (waterFootprint(atlas, left, right, first, last)) waterQuads.set(quad);
                    } else if (dryFootprint(atlas, left, right, first, last)) {
                        dryQuads.set(quad);
                    }
                }
            }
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
                    if (atlas.shorelineCell(Math.floorMod(col, atlas.columns()), row)) return false;
                }
            }
            return true;
        }

        public RingWallStyle wallStyle() { return wallStyle; }

        public int segments() { return segments; }
        public int bands() { return bands; }
        public int vertexCount() {
            int surface = Math.multiplyExact(Math.multiplyExact(segments, bands), 6);
            if (layers != null) surface = Math.addExact(surface, layers.faces * 6);
            // Four wall faces, bounded cap bands on both rims, two terrain edges.
            return bridgeRims ? Math.addExact(surface,
                    Math.multiplyExact(segments, 36 + 12 * capBands)) : surface;
        }

        public int[] layerOffsets() {
            return layers == null || layers.faces == 0 ? null : layers.offsets;
        }

        /** Emits the two consistently wound triangles for every finite quad. */
        public void emitTriangles(VertexConsumer consumer) {
            Objects.requireNonNull(consumer, "consumer");
            for (int segment = 0; segment < segments; segment++) {
                for (int band = 0; band < bands; band++) {
                    int a = index(segment, band), b = index(segment + 1, band);
                    int c = index(segment + 1, band + 1), d = index(segment, band + 1);
                    boolean dry = dryQuads.get(segment * bands + band);
                    float tag = surfaceTag(segment, band);
                    emitTriangle(consumer, a, b, c, dry, tag);
                    emitTriangle(consumer, a, c, d, dry, tag);
                }
            }
            consumer.sideColor(-1);
            if (bridgeRims) {
                for (int segment = 0; segment < segments; segment++) {
                    emitVerticalBridgeQuad(consumer, segment, bridgeMinimumZ,
                            MINIMUM_BRIDGE_TEXTURE_V, false);
                    emitVerticalBridgeQuad(consumer, segment, bridgeMaximumZ,
                            MAXIMUM_BRIDGE_TEXTURE_V, false);
                    emitVerticalBridgeQuad(consumer, segment, outerMinimumZ,
                            OUTER_BRIDGE_TEXTURE_V, true);
                    emitVerticalBridgeQuad(consumer, segment, outerMaximumZ,
                            OUTER_BRIDGE_TEXTURE_V, true);
                    for (int depth = 0; depth < capBands; depth++) {
                        emitTopBridgeQuad(consumer, segment, depth, outerMinimumZ, bridgeMinimumZ);
                        emitTopBridgeQuad(consumer, segment, depth, outerMaximumZ, bridgeMaximumZ);
                    }
                    emitTerrainEdge(consumer, segment, 0);
                    emitTerrainEdge(consumer, segment, bands);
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
            consumer.sideColor(edgeColors[color]);
            float u = upperU[color] + 2.0F, v = upperV[color];
            // Share the exact top lattice. The lower edge is hidden inside the
            // crest, including decay, so mountains cannot leave an open sky slit.
            float y0 = Math.min(heights[a], lowestCrest(segment) - 2.0F);
            float y1 = Math.min(heights[b], lowestCrest(segment + 1) - 2.0F);
            float z = positionsZ[a];
            emitLatticeVertex(consumer, a, u, v);
            emitLatticeVertex(consumer, b, u, v);
            emitBridgeVertex(consumer, segment + 1, y1, z, u, v);
            emitLatticeVertex(consumer, a, u, v);
            emitBridgeVertex(consumer, segment + 1, y1, z, u, v);
            emitBridgeVertex(consumer, segment, y0, z, u, v);
        }

        private void emitBridgeVertex(VertexConsumer consumer, int segment, float y, float z,
                                      float u, float v) {
            double radius = geometry.physicalRadiusAt(y);
            consumer.intrinsic(segment == segments ? 0f : (float)((double)segment * geometry.circumferenceBlocks() / segments), y, z);
            consumer.vertex((float)(radius * sine[segment]), (float)(-radius * cosine[segment]),
                    z, u, v);
        }

        /**
         * Returns one emitted triangle-list vertex for focused continuity
         * tests. The ordering is north-west, north-east, south-east,
         * north-west, south-east, south-west.
         */
        public Vertex triangleVertex(int segment, int band, int vertex) {
            if (segment < 0 || segment >= segments || band < 0 || band >= bands) {
                throw new IndexOutOfBoundsException("mesh cell outside surface lattice");
            }
            if (vertex < 0 || vertex >= 6) {
                throw new IndexOutOfBoundsException("triangle vertex must be in [0, 6)");
            }
            int a = index(segment, band), b = index(segment + 1, band);
            int c = index(segment + 1, band + 1), d = index(segment, band + 1);
            int point = switch (vertex) { case 0, 3 -> a; case 1 -> b; case 2, 4 -> c; default -> d; };
            boolean dry = dryQuads.get(segment * bands + band);
            int color = vertex < 3 ? triangleColorIndex(a, b, c, dry) : triangleColorIndex(a, c, d, dry);
            return new Vertex(positionsX[point], positionsY[point], positionsZ[point],
                    taggedU(surfaceTag(segment, band), color < 0 ? textureU[point] : upperU[color] + (upperSideColor[color] < 0 ? 0 : 2)),
                    color < 0 ? textureV[point] : upperV[color]);
        }

        // Negative U is reserved for flat, fully wet footprints. Keep the layer
        // tag in its magnitude so the two-layer handoff still selects one surface.
        private float surfaceTag(int segment, int band) {
            float layer = (layers != null && layers.covered.get(segment * bands + band)) ? RingLayerBand.ORIGINAL : 0f;
            return waterQuads.get(segment * bands + band) ? -1f - layer : layer;
        }

        private static float taggedU(float tag, float u) {
            return tag < 0f ? tag - u : tag + u;
        }

        private int triangleColorIndex(int a, int b, int c, boolean dry) {
            int highest = heights[a] >= heights[b] ? a : b;
            if (heights[c] > heights[highest]) highest = c;
            if (dry && upperSideColor[highest] < 0) return -1;
            float lowest = Math.min(heights[a], Math.min(heights[b], heights[c]));
            return heights[highest] - lowest >= steepHeightThreshold ? highest : -1;
        }

        private void emitTriangle(VertexConsumer consumer, int a, int b, int c, boolean dry, float tag) {
            int color = triangleColorIndex(a, b, c, dry);
            consumer.sideColor(color < 0 ? -1 : upperSideColor[color]);
            emitVertex(consumer, a, color, tag);
            emitVertex(consumer, b, color, tag);
            emitVertex(consumer, c, color, tag);
        }

        private void emitVertex(VertexConsumer consumer, int point, int color, float tag) {
            // Constant texel-centre UVs on a steep face take the upper sample's
            // colour down the face. Zero UV derivatives also avoid mip filtering
            // the lower sand/water back into that face. Gentle slopes retain UVs.
            emitLatticeVertex(consumer, point,
                    taggedU(tag, color < 0 ? textureU[point] : upperU[color] + (upperSideColor[color] < 0 ? 0 : 2)),
                    color < 0 ? textureV[point] : upperV[color]);
        }

        private void emitLatticeVertex(VertexConsumer consumer, int point, float u, float v) {
            int segment = point % columns;
            // U=1 and U=0 have identical canonical geometry, including GPU rounding.
            float x = segment == segments ? 0.0F
                    : (float)((double)segment * geometry.circumferenceBlocks() / segments);
            if (layers != null) consumer.underlayDrop(layers.drop[point] & 255);
            consumer.intrinsic(x, heights[point], positionsZ[point]);
            consumer.vertex(positionsX[point], positionsY[point], positionsZ[point], u, v);
        }

        /** Ground uses the original lattice where the two surfaces meet. Adjacent canopy
         * quads share roof vertices and only exposed edges need a vertical face. */
        private final class Layers {
            final short[] spans;
            final byte[] drop;
            final short[] stored;
            final int[] rgb;
            final BitSet covered = new BitSet();
            final BitSet caps = new BitSet();
            // A canopy below a bridge is not a sloping continuation of its roof.
            final BitSet separate = new BitSet();
            final int[] offsets = new int[segments + 1];
            int faces;
            Layers(int size) {
                spans = new short[size];
                drop = new byte[size];
                stored = new short[size];
                rgb = new int[size];
            }
            void set(int i, int span, int y, int color) {
                spans[i] = (short)span;
                stored[i] = (short)y;
                rgb[i] = color;
            }
            int top(int i) {
                int span = spans[i] & 65535;
                return stored[i] + ((span & 0x8000) == 0 ? 0 : thickness(i) + (span & 31));
            }
            int thickness(int i) { return ((spans[i] >>> 5) & 15) + 1; }
            int other(int i) {
                return net.minecraft.world.level.material.MapColor.byId((spans[i] >>> 9) & 63).col;
            }
            // A pier narrower than the Medium lattice can turn into a tall
            // pyramid. Only lower the nearby underlay where both flanks
            // independently agree on a much lower floor. Never cross a rim.
            void findNarrowCrests() {
                if (segments < 5 || geometry.circumferenceBlocks() > 4L * segments) return;
                for (int z = 2; z < bands - 1; z++) {
                    int row = z * columns;
                    for (int x = 0; x < segments; x++) {
                        int i = row + x;
                        if (spans[i] != 0) continue;
                        drop[i] = (byte)underlayDrop(heights, columns, bands, x, z);
                    }
                    drop[row + segments] = drop[row];
                }
            }

            void classify() {
                for (int x = 0; x < segments; x++) for (int z = 0; z < bands; z++) {
                    int a = index(x, z), b = a + 1, d = a + columns, c = d + 1;
                    if ((spans[a] | spans[b] | spans[c] | spans[d]) == 0) continue;
                    int q = x * bands + z;
                    covered.set(q);
                    faces++;
                    // A split sample owns the quad beginning at its lattice point.
                    if (spans[a] != 0) {
                        caps.set(q);
                        faces += 2;
                        if (disjoint(a, b) || disjoint(a, c) || disjoint(a, d)) separate.set(q);
                    }
                }
                for (int q = caps.nextSetBit(0); q >= 0; q = caps.nextSetBit(q + 1)) {
                    for (int edge = 0; edge < 4; edge++) if (!neighbour(q, edge)) faces++;
                }
            }
            boolean disjoint(int owner, int corner) {
                int source = capSource(corner);
                return Math.max(top(owner) - thickness(owner) - top(source),
                        top(source) - thickness(source) - top(owner)) >= 12;
            }

            boolean neighbour(int q, int edge) {
                if (separate.get(q)) return false;
                int next = switch (edge) {
                    case 0 -> q % bands == 0 ? -1 : q - 1;
                    case 1 -> (q + bands) % (segments * bands);
                    case 2 -> q % bands == bands - 1 ? -1 : q + 1;
                    default -> Math.floorMod(q - bands, segments * bands);
                };
                return next >= 0 && caps.get(next) && !separate.get(next);
            }

            // A boundary vertex can belong to two different caps. Resolve its height once
            // from incident owners in canonical order, including across the periodic seam.
            int capSource(int i) {
                if (spans[i] != 0) return i;
                int x = i % columns;
                int left = x == 0 ? i + segments - 1 : i - 1;
                if (spans[left] != 0) return left;
                if (i >= columns && spans[i - columns] != 0) return i - columns;
                return left - columns;
            }

            void point(VertexConsumer out, int i, int face, int owner) {
                int color;
                float y;
                if (face == 0) {
                    if (spans[i] == 0) { y = heights[i]; color = edgeColors[i]; }
                    else { y = top(i) - thickness(i) - (spans[i] & 31); color = spans[i] < 0 ? rgb[i] : other(i); }
                } else {
                    int source = owner >= 0 ? owner : capSource(i);
                    y = top(source) - (face == 2 ? thickness(source) : 0);
                    color = spans[source] < 0 ? other(source) : rgb[source];
                }
                if (face == 0 && spans[i] == 0) out.underlayDrop(drop[i] & 255);
                out.sideColor(color);
                emitBridgeVertex(out, i % columns, y, positionsZ[i], RingLayerBand.REPLACEMENT, 0.5f);
            }
            void quad(VertexConsumer out, int owner, int a, int b, int c, int d, int f, int g) {
                point(out, a, f, owner); point(out, b, f, owner); point(out, c, g, owner);
                point(out, a, f, owner); point(out, c, g, owner); point(out, d, g, owner);
            }
            void emit(VertexConsumer out) {
                int nextSegment = 0;
                int position = vertexCount() - faces * 6;
                for (int q = covered.nextSetBit(0); q >= 0; q = covered.nextSetBit(q + 1)) {
                    int a = index(q / bands, q % bands), b = a + 1, d = a + columns, c = d + 1;
                    while (nextSegment <= q / bands) offsets[nextSegment++] = position;
                    position += 6;
                    quad(out, -1, a, b, c, d, 0, 0);
                    if (!caps.get(q)) continue;
                    int owner = separate.get(q) ? a : -1;
                    position += 12;
                    quad(out, owner, a, b, c, d, 1, 1);
                    quad(out, owner, d, c, b, a, 2, 2);
                    if (!neighbour(q, 0)) { quad(out, owner, b, a, a, b, 1, 2); position += 6; }
                    if (!neighbour(q, 1)) { quad(out, owner, c, b, b, c, 1, 2); position += 6; }
                    if (!neighbour(q, 2)) { quad(out, owner, d, c, c, d, 1, 2); position += 6; }
                    if (!neighbour(q, 3)) { quad(out, owner, a, d, d, a, 1, 2); position += 6; }
                }
                while (nextSegment <= segments) offsets[nextSegment++] = position;
            }
        }

        private int index(int segment, int band) {
            return Math.addExact(Math.multiplyExact(band, columns), segment);
        }
    }

    /** Physical coordinates are shared; steep faces may select independent upper-sample UVs. */
    public record Vertex(float x, float y, float z, float u, float v) { }
}
