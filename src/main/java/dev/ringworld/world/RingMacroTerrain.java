package dev.ringworld.world;

/** Fast seed-derived macro terrain shared by chunk generation, previews, and tests. */
public final class RingMacroTerrain {
    private static final int[] HARMONICS = {1, 2, 3, 5, 8, 13};
    private final RingGeometry geometry;
    private final long seed;
    private final RingWorldGenerationSettings settings;
    private final double[] amplitude = new double[HARMONICS.length];
    private final double[] phase = new double[HARMONICS.length];
    private final double weight;
    private final double widthPhase;
    private volatile RingRiverRoute route;

    /** Bind once at generator setup, before dispatching chunk work. */
    public void planRiver(int seaLevel, net.minecraft.world.level.biome.Climate.Sampler sampler) {
        if (settings.valleyRiver()) {
            if (route != null) throw new IllegalStateException("River already planned");
            route = new RingRiverRoute(geometry, seed, seaLevel, sampler);
        }
    }

    double adjust(Mode mode, double base, int y, int sea, double land, double river, int x, int z) {
        if (!settings.valleyRiver()) return mode.adjust(base, y, sea, land, river);
        // Keep the native surface estimate, including the mountain above the bore.
        double nativeValue = land == 0.0 ? base : mode.adjust(base, y, sea, land, 0.0);
        if (mode != Mode.FINAL_DENSITY || river <= 0.0) return nativeValue;
        // A rounded bore tapers out at both banks. Its upper limit leaves
        // natural rock intact above the arch, even in very high terrain.
        double dy = y - sea;
        if (dy > 10 || dy < -6) return nativeValue;
        double height = dy <= 0 ? 10.5 : archHeight(x, z);
        // Vary the shoulders above the waterline without altering the bed
        // or the crown. The envelope vanishes at both ends of the profile.
        double profile = river;
        if (dy > 0 && river < 1.0) {
            double ledge = rock(x, z, 8, seed ^ 0x726f636bL);
            profile += (ledge - 0.5) * 1.5 * river * (1.0 - river);
        }
        double inside = Math.min(dy + 6.5 * river, height * profile - dy);
        if (inside <= 0.0) return nativeValue;
        return Math.min(nativeValue, -Math.min(1.0, inside * 0.55));
    }

    // Broader chambers alternate with low ledges. Offset veins on either
    // side so that the two walls do not recede together like a pipe.
    double archHeight(int x, int z) {
        double chamber = rock(x, z, 16, seed ^ 0x64726970L);
        double vein = rock(x, z, 8, ~seed);
        double rubble = rock(x, z, 4, seed);
        return 5.5 + 5.0 * Math.max(0, Math.min(1, 1.05 * chamber + 0.79 * vein + 0.42 * rubble - 0.63));
    }

    // Only the ice edge varies. Always reserve at least five blocks and
    // stop well inside the wetted bed even at the narrowest meanders.
    double iceMargin(int x, boolean north, double width) {
        long bank = seed ^ (north ? 0x4e4f525448L : 0x534f555448L);
        double opening = 0.72 * rock(x, 0, 16, bank) + 0.28 * rock(x, 0, 4, ~bank);
        return 2.5 + Math.min(7.0, width * 0.65) * opening * opening;
    }

    /** Check every column, including pieces straddling a periodic join. */
    public boolean intersectsBoatLane(int minX, int maxX, int minZ, int maxZ) {
        return route().intersectsBoatLane(minX, maxX, minZ, maxZ);
    }

    /** Smallest lateral shift clearing the full lane over a template's length.
     * Keep the original start, template, loot and the vanilla height pass. */
    public int templateShift(int minX, int maxX, int minZ, int maxZ, int wall) {
        double low = Double.POSITIVE_INFINITY, high = Double.NEGATIVE_INFINITY;
        for (int x = minX; x <= maxX; x++) {
            double centre = riverCenterZ(x);
            low = Math.min(low, centre);
            high = Math.max(high, centre);
        }
        return fitTemplate(low, high, minZ, maxZ, geometry.minWidthZ() + wall, geometry.maxWidthZ() - wall);
    }

    static int fitTemplate(double low, double high, int minZ, int maxZ, int first, int last) {
        if (minZ > high + 2.5 || maxZ < low - 2.5) return 0;
        int north = (int)Math.floor(low - 4) - maxZ;
        int south = (int)Math.ceil(high + 4) - minZ;
        boolean fitsNorth = minZ + north >= first && north >= -32;
        boolean fitsSouth = maxZ + south <= last && south <= 32;
        if (fitsNorth && (!fitsSouth || -north <= south)) return north;
        return fitsSouth ? south : 0;
    }

    private double rock(int x, int z, int step, long salt) {
        int col = geometry.wrapBlockX(x) / step;
        int next = (col + 1) % (geometry.circumferenceBlocks() / step);
        int row = Math.floorDiv(z, step);
        double u = (double)Math.floorMod(x, step) / step;
        double v = (double)Math.floorMod(z, step) / step;
        u = u * u * (3 - 2 * u);
        v = v * v * (3 - 2 * v);
        long a = salt ^ ((long)row << 32), b = salt ^ ((long)(row + 1) << 32);
        return (1 - v) * ((1 - u) * unit(mix(a ^ col)) + u * unit(mix(a ^ next)))
                + v * ((1 - u) * unit(mix(b ^ col)) + u * unit(mix(b ^ next)));
    }

    public RingMacroTerrain(RingGeometry geometry, long seed, RingWorldGenerationSettings settings) {
        this.geometry = geometry;
        this.seed = seed;
        this.settings = settings;
        // The harmonics depend only on the seed. Preserve the original
        // evaluation order, including division by the sum after sampling.
        double sum = 0.0;
        for (int i = 0; i < HARMONICS.length; i++) {
            int harmonic = HARMONICS[i];
            long hash = mix(seed ^ 0x52495645524C4F4FL ^ harmonic * 0x9E3779B97F4A7C15L);
            amplitude[i] = (0.55 + unit(hash) * 0.45) / Math.pow(harmonic, 0.78);
            phase[i] = unit(hash >>> 27) * Math.PI * 2.0;
            sum += amplitude[i];
        }
        weight = sum;
        widthPhase = unit(mix(seed ^ 0x57494454484C4F4FL)) * Math.PI * 2.0;
    }

    // Shared scalar policy. Each adapter retains the game's native
    // iteration order and rounds only at the API boundary.
    enum Mode {
        CONTINENTS, SURFACE, FINAL_DENSITY;

        double adjust(double base, int y, int seaLevel, double land, double river) {
            return switch (this) {
                case CONTINENTS -> Math.max(-1.0, Math.min(1.0, base + land * 0.62));
                case SURFACE -> Math.min(base + land * 13.0,
                        river > 0.0 ? seaLevel - 1.0 + (1.0 - river) * 4.0 : Double.POSITIVE_INFINITY);
                case FINAL_DENSITY -> {
                    double surfaceBand = Math.max(0.0,
                            1.0 - Math.abs(y - seaLevel) / 64.0);
                    double density = base + land * 0.36 * surfaceBand;
                    // An absolute channel floor survives vanilla density-scale
                    // changes between Minecraft versions. The core cuts seven
                    // blocks below sea level; the smooth influence raises that
                    // floor into natural banks before returning to untouched
                    // terrain. Aquifers and surface rules still own the water,
                    // bed material, decoration, and local cave interaction.
                    double channelFloor = seaLevel - 7.0 + (1.0 - river) * 9.0;
                    if (river > 0.0 && y >= channelFloor) {
                        density = Math.min(density, -0.35 - river * 0.65);
                    }
                    yield density;
                }
            };
        }
    }

    public boolean active() {
        return settings.layout() == RingWorldLayout.ARCHIPELAGO || settings.continuousRiver();
    }

    /** -1 is deep water preference; +1 is island interior. Seam-periodic by construction. */
    public double landBias(double blockX, double blockZ) {
        if (settings.layout() != RingWorldLayout.ARCHIPELAGO) return 0.0;
        double x = geometry.wrapX(blockX);
        double best = islandScore(x, blockZ, 0.0, 0.0,
                Math.min(220.0, geometry.circumferenceBlocks() * 0.08),
                Math.min(68.0, geometry.widthBlocks() * 0.32));
        double cellSizeX = Math.max(192.0, Math.min(448.0, geometry.circumferenceBlocks() / 12.0));
        double cellSizeZ = Math.max(96.0, Math.min(192.0, geometry.widthBlocks() * 0.62));
        int cellCountX = Math.max(1, (int)Math.round(geometry.circumferenceBlocks() / cellSizeX));
        int baseX = Math.min(cellCountX - 1,
                (int)(x * cellCountX / geometry.circumferenceBlocks()));
        int baseZ = (int)Math.floor((blockZ - geometry.minWidthZ()) / cellSizeZ);
        for (int dx = -1; dx <= 1; dx++) {
            int cellX = Math.floorMod(baseX + dx, cellCountX);
            for (int dz = -1; dz <= 1; dz++) {
                int cellZ = baseZ + dz;
                long hash = mix(seed ^ (long)cellX * 0x9E3779B97F4A7C15L
                        ^ (long)cellZ * 0xD1B54A32D192ED03L);
                double centerX = (cellX + unit(hash)) * geometry.circumferenceBlocks() / cellCountX;
                double centerZ = geometry.minWidthZ() + (cellZ + unit(hash >>> 21)) * cellSizeZ;
                double radiusX = 74.0 + unit(hash >>> 42) * 150.0;
                double radiusZ = 24.0 + unit(mix(hash)) * Math.min(60.0, geometry.widthBlocks() * 0.23);
                best = Math.max(best, islandScore(x, blockZ, centerX, centerZ, radiusX, radiusZ));
            }
        }
        if (best <= 0.0) return -0.82;
        double smooth = best * best * (3.0 - 2.0 * best);
        return -0.82 + smooth * 1.82;
    }

    private RingRiverRoute route() {
        var current = route;
        if (current == null) throw new IllegalStateException("Missing periodic river climate");
        return current;
    }

    /** Old saves retain their exact harmonic centreline. */
    public double riverCenterZ(double blockX) {
        if (settings.valleyRiver()) return route().centre(geometry.wrapX(blockX));
        double angle = Math.PI * 2.0 * geometry.wrapX(blockX) / geometry.circumferenceBlocks();
        double room = Math.max(4.0, geometry.widthBlocks() * 0.21);
        double value = 0.0;
        for (int i = 0; i < HARMONICS.length; i++) {
            value += Math.sin(angle * HARMONICS[i] + phase[i]) * amplitude[i];
        }
        return value / weight * room;
    }

    public double riverWidth(double blockX) {
        if (settings.valleyRiver()) return route().width(geometry.wrapX(blockX));
        double angle = Math.PI * 2.0 * geometry.wrapX(blockX) / geometry.circumferenceBlocks();
        double base = Math.max(6.0, Math.min(15.0, geometry.widthBlocks() * 0.055));
        return base * (0.82 + 0.18 * Math.sin(angle * 7.0 + widthPhase));
    }

    /** 0 outside the banks, 1 in the channel core. */
    public double riverInfluence(double blockX, double blockZ) {
        if (!settings.continuousRiver()) return 0.0;
        double centre = riverCenterZ(blockX);
        double width = riverWidth(blockX);
        if (settings.valleyRiver()) return bore(centre, width, blockZ);
        double distance = Math.abs(blockZ - centre);
        double bank = Math.max(5.0, width * 0.65);
        if (distance >= width + bank) return 0.0;
        if (distance <= width) return 1.0;
        double t = 1.0 - (distance - width) / bank;
        return t * t * (3.0 - 2.0 * t);
    }

    static double bore(double centre, double width, double z) {
        double t = Math.max(0.0, (Math.abs(z - centre) - 2.0) / (width * 1.65));
        return Math.max(0.0, 1.0 - t * t);
    }

    private double islandScore(double x, double z, double centerX, double centerZ,
                               double radiusX, double radiusZ) {
        double dx = geometry.shortestCircumferenceDelta(centerX, x) / Math.max(1.0, radiusX);
        double dz = (z - centerZ) / Math.max(1.0, radiusZ);
        // The two edge waves add at most 0.095. Past radius 1.1 the
        // clamped result is always zero, even at their joint maximum.
        double squared = dx * dx + dz * dz;
        if (squared >= 1.21) return 0.0;
        double distance = Math.sqrt(squared);
        double edge = 0.06 * Math.sin(dx * 11.0 + dz * 7.0 + seed * 0.000001)
                + 0.035 * Math.sin(dx * 23.0 - dz * 17.0 + seed * 0.000003);
        return Math.max(0.0, Math.min(1.0, 1.0 - distance + edge));
    }

    private static double unit(long value) {
        return (value & 0x1F_FFFFL) / (double)0x20_0000L;
    }

    private static long mix(long value) {
        value ^= value >>> 30;
        value *= 0xBF58476D1CE4E5B9L;
        value ^= value >>> 27;
        value *= 0x94D049BB133111EBL;
        return value ^ value >>> 31;
    }
}
