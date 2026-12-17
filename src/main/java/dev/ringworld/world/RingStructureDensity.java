package dev.ringworld.world;

/** Deterministic, periodic second candidate grid used by the opt-in structure-density setting. */
public final class RingStructureDensity {
    private RingStructureDensity() { }

    /** Extra attempts are proportional to area. Keep the sparse families sparse
     * and skip dense placements, including the per-chunk frequency rolls. */
    public static boolean finiteCandidate(long seed, RingGeometry geometry, String family,
                                          int spacing, int separation, int chunkX, int chunkZ) {
        double rate = switch (family) {
            case "villages", "desert_pyramids", "igloos", "jungle_temples", "swamp_huts",
                    "trail_ruins", "ruined_portals" -> 0.85;
            case "pillager_outposts", "ancient_cities", "trial_chambers", "shipwrecks",
                    "ocean_ruins" -> 0.55;
            case "woodland_mansions" -> 0.30;
            default -> 0.0;
        };
        if (rate == 0.0 || spacing <= separation || spacing < 8) return false;
        int rim = Math.min(3, geometry.widthChunks() / 8);
        int height = geometry.widthChunks() - 2 * rim;
        int z = chunkZ - geometry.minChunkZ() - rim;
        if (z < 0 || z >= height) return false;

        int width = geometry.circumferenceChunks();
        int x = Math.floorMod(chunkX, width);
        int rows = Math.max(1, (int)Math.round((double)height / spacing));
        double attempts = rate * width * height / ((double)spacing * spacing);
        // Fractional budgets on small rings must not force a mansion every seed.
        long salt = mix(seed ^ (long)family.hashCode() * 0x9E3779B97F4A7C15L);
        if (attempts < 1 && (salt >>> 11) * 0x1.0p-53 >= attempts) return false;
        int cols = Math.max(1, Math.min(width / (separation + 1), (int)Math.round(attempts / rows)));
        int col = (int)((long)x * cols / width);
        int row = (int)((long)z * rows / height);
        long hash = mix(salt ^ (long)col * 0xD1B54A32D192ED03L ^ (long)row * 0x94D049BB133111EBL);
        return x == pick(col, cols, width, separation, hash)
                && z == pick(row, rows, height, separation, hash >>> 32);
    }

    private static int pick(int cell, int count, int size, int separation, long bits) {
        // ceil is the inverse boundary for floor(position * count / size).
        int start = (int)(((long)cell * size + count - 1) / count);
        int end = (int)(((long)(cell + 1) * size + count - 1) / count);
        int padding = count == 1 ? 0 : Math.min(separation, end - start - 1);
        return start + padding / 2 + Math.floorMod(bits, end - start - padding);
    }

    /** Test neighbouring vanilla regions without loading chunks or recursively
     * calling the placement hook. Split the search at the canonical seam. */
    public static boolean clearOfVanilla(long seed, RingGeometry geometry,
            net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement placement,
            int chunkX, int chunkZ) {
        int gap = placement.separation();
        int spacing = placement.spacing();
        int width = geometry.circumferenceChunks();
        int x = Math.floorMod(chunkX, width);
        for (int image = -1; image <= 1; image++) {
            int centre = x + image * width;
            int lo = Math.max(0, centre - gap), hi = Math.min(width - 1, centre + gap);
            if (lo > hi) continue;
            int minZ = Math.max(geometry.minChunkZ(), chunkZ - gap);
            int maxZ = Math.min(geometry.maxChunkZ(), chunkZ + gap);
            for (int cx = lo / spacing; cx <= hi / spacing; cx++) {
                for (int cz = Math.floorDiv(minZ, spacing); cz <= Math.floorDiv(maxZ, spacing); cz++) {
                    var pos = placement.getPotentialStructureChunk(seed, cx * spacing, cz * spacing);
                    if (pos.x >= lo && pos.x <= hi && pos.z >= minZ && pos.z <= maxZ) return false;
                }
            }
        }
        return true;
    }

    /** Exact format-1 grid for saved worlds. */
    public static boolean isAdditionalCandidate(long seed, RingGeometry geometry, int structureSalt,
                                                 int vanillaSpacing, int separation,
                                                 int chunkX, int chunkZ) {
        int circumferenceChunks = geometry.circumferenceChunks();
        int canonicalX = Math.floorMod(chunkX, circumferenceChunks);
        int spacing = Math.max(separation + 1, (int)Math.round(vanillaSpacing * 0.70));
        int cellsX = Math.max(1, (int)Math.round((double)circumferenceChunks / spacing));
        int cellX = Math.min(cellsX - 1, (int)((long)canonicalX * cellsX / circumferenceChunks));
        int startX = (int)((long)cellX * circumferenceChunks / cellsX);
        int endX = (int)((long)(cellX + 1) * circumferenceChunks / cellsX);
        int spanX = Math.max(1, endX - startX);

        int cellZ = Math.floorDiv(chunkZ, spacing);
        long hash = mix(seed ^ Integer.toUnsignedLong(structureSalt) * 0x9E3779B97F4A7C15L
                ^ (long)cellX * 0xD1B54A32D192ED03L ^ (long)cellZ * 0x94D049BB133111EBL);
        int margin = Math.min(separation, Math.max(0, Math.min(spanX, spacing) / 3));
        int xRange = Math.max(1, spanX - margin);
        int zRange = Math.max(1, spacing - margin);
        int candidateX = Math.floorMod(startX + margin / 2
                + (int)Math.floorMod(hash, xRange), circumferenceChunks);
        int candidateZ = cellZ * spacing + margin / 2
                + (int)Math.floorMod(hash >>> 32, zRange);

        int rimMargin = Math.min(3, Math.max(0, geometry.widthChunks() / 8));
        int minZ = Math.floorDiv(geometry.minWidthZ(), 16) + rimMargin;
        int maxZ = Math.floorDiv(geometry.maxWidthZ(), 16) - rimMargin;
        return canonicalX == candidateX && chunkZ == candidateZ
                && chunkZ >= minZ && chunkZ <= maxZ;
    }

    /** Periodic X and finite Z have independent locate extents. */
    public static SearchBounds searchBounds(RingGeometry geometry, int originChunkX, int originChunkZ,
                                            int searchRadius, int spacing) {
        if (searchRadius < 0 || spacing <= 0) throw new IllegalArgumentException("invalid locate range");
        long radius = ((long) searchRadius + 1L) * spacing;
        int circumference = geometry.circumferenceChunks();
        long periodicRadius = Math.min(circumference / 2L, radius);
        int count = (int) Math.min(circumference, 2L * periodicRadius + 1L);
        int start = (int) Math.floorMod((long) originChunkX - periodicRadius, circumference);
        int minZ = (int) Math.max(geometry.minChunkZ(), Math.min(Integer.MAX_VALUE, (long) originChunkZ - radius));
        int maxZ = (int) Math.min(geometry.maxChunkZ(), Math.max(Integer.MIN_VALUE, (long) originChunkZ + radius));
        return new SearchBounds(start, count, circumference, minZ, maxZ);
    }

    public record SearchBounds(int startX, int countX, int circumferenceChunks, int minZ, int maxZ) {
        public int canonicalX(int offset) {
            if (offset < 0 || offset >= countX) throw new IndexOutOfBoundsException(offset);
            return (int) (((long) startX + offset) % circumferenceChunks);
        }
    }

    private static long mix(long value) {
        value ^= value >>> 30;
        value *= 0xBF58476D1CE4E5B9L;
        value ^= value >>> 27;
        value *= 0x94D049BB133111EBL;
        return value ^ value >>> 31;
    }
}
