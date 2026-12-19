package dev.ringworld.server;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingGeometry;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.minecraft.world.level.levelgen.structure.structures.NetherFortressPieces;
import net.minecraft.world.level.levelgen.structure.structures.NetherFortressStructure;

/** Reserve one vanilla complex slot on a finite Nether. No chunk loads or second placement grid. */
record RingFortress(ChunkGeneratorStructureState state, StructureStart start, Structure bastion) {
    private static final int LIMIT = 64;

    static RingFortress plan(ServerLevel level, RingGeometry ring) {
        var state = level.getChunkSource().getGeneratorState();
        for (var holder : state.possibleStructureSets()) {
            if (holder.unwrapKey().filter(BuiltinStructureSets.NETHER_COMPLEXES::equals).isEmpty()) continue;
            var set = holder.value();
            if (!(set.placement() instanceof RandomSpreadStructurePlacement spread)
                    || set.structures().size() != 2) break;
            var fortress = find(set, BuiltinStructures.FORTRESS);
            var bastion = find(set, BuiltinStructures.BASTION_REMNANT);
            if (fortress == null || !(fortress.value() instanceof NetherFortressStructure)
                    || bastion == null || !(bastion.value() instanceof JigsawStructure)) break;

            // Prefer a slot that would already have a fortress, using vanilla's
            // first weighted draw. Check actual pieces before accepting a layout.
            long seed = state.getLevelSeed();
            List<Candidate> slots = new ArrayList<>();
            int visited = 0;
            int spacing = spread.spacing();
            if (spacing <= 0) break;
            for (int x = 0; x < ring.circumferenceChunks() && visited < LIMIT; x += spacing) {
                for (int z = 0; z < ring.widthChunks() && visited < LIMIT; z += spacing) {
                    visited++;
                    var pos = spread.getPotentialStructureChunk(seed, x, z);
                    if (pos.x() < 0 || pos.x() >= ring.circumferenceChunks()
                            || pos.z() < 0 || pos.z() >= ring.widthChunks()
                            || !spread.isStructureChunk(state, pos.x(), pos.z())) continue;
                    slots.add(new Candidate(pos, firstPick(set, seed, pos) == fortress));
                }
            }
            Predicate<ChunkPos> allowsBastion = pos -> RingFortressLayout.allowsBastion(level, bastion.value(), pos, seed);
            var start = choose(slots, seed, allowsBastion, (pos, layoutSeed) -> {
                var layout = RingFortressLayout.generate(level, fortress, pos, layoutSeed);
                if (layout == null || layout.getPieces().isEmpty()) return null;
                for (var piece : layout.getPieces()) {
                    if (!(piece instanceof NetherFortressPieces.MonsterThrone)) continue;
                    var point = spawner(piece.getBoundingBox(), piece.getOrientation());
                    if (point == null || level.isOutsideBuildHeight(point) || !withinReferences(pos, point)) continue;
                    RingWorldMod.LOGGER.info("[torus] fortress reserved at {},{} blaze {},{},{} layout seed {}",
                            pos.x(), pos.z(), ring.wrapBlockX(point.getX()), point.getY(),
                            ring.wrapBlockZ(point.getZ()), layoutSeed);
                    return layout;
                }
                return null;
            });
            if (start != null) {
                return new RingFortress(state, start, bastion.value());
            }
        }
        // Never inject foreign structures into a dimension with custom exclusions.
        RingWorldMod.LOGGER.warn("[torus] No eligible vanilla fortress with a blaze spawner. Check structure sets and biomes.");
        return null;
    }

    private static Holder<Structure> find(StructureSet set, ResourceKey<Structure> key) {
        for (var entry : set.structures()) {
            if (entry.structure().unwrapKey().filter(key::equals).isPresent()) return entry.structure();
        }
        return null;
    }

    private static Holder<Structure> firstPick(StructureSet set, long seed, ChunkPos pos) {
        var random = new WorldgenRandom(new LegacyRandomSource(0L));
        random.setLargeFeatureSeed(seed, pos.x(), pos.z());
        var first = set.structures().getFirst();
        return random.nextInt(first.weight() + set.structures().getLast().weight()) < first.weight()
                ? first.structure() : set.structures().getLast().structure();
    }

    record Candidate(ChunkPos position, boolean fortressFirst) {}

    static <T> T choose(List<Candidate> slots, long seed, Predicate<ChunkPos> allowsBastion,
                        BiFunction<ChunkPos, Long, T> generate) {
        if (slots.isEmpty()) return null;
        for (Candidate candidate : slots) {
            if (!candidate.fortressFirst()) continue;
            T result = generate.apply(candidate.position(), seed);
            if (result != null) return result;
        }
        // A winning bastion still fails in basalt deltas. Ask for the actual
        // starting piece's biome before displacing any eligible bastion. No
        // need to resolve the jigsaw pool if a direct fortress already works.
        List<ChunkPos> bastions = new ArrayList<>();
        for (Candidate candidate : slots) {
            if (candidate.fortressFirst()) continue;
            if (allowsBastion.test(candidate.position())) {
                bastions.add(candidate.position());
                continue;
            }
            T result = generate.apply(candidate.position(), seed);
            if (result != null) return result;
        }
        for (var site : bastions) {
            T result = generate.apply(site, seed);
            if (result != null) return result;
        }
        // The first stock site is inside the first 27 x 27 grid region on every
        // supported size. A fixed sequence makes coverage of that finite domain
        // testable independently of the world seed. It changes no placement RNG.
        for (long fallback = 0; fallback < LIMIT; fallback++) {
            T result = generate.apply(slots.get(0).position(), fallback);
            if (result != null) return result;
        }
        return null;
    }

    // MonsterThrone.postProcess places its spawner at the local coordinates (3, 5, 5).
    static BlockPos spawner(BoundingBox b, Direction facing) {
        if (facing == null) return null;
        int y = b.minY() + 5;
        return switch (facing) {
            case NORTH -> new BlockPos(b.minX() + 3, y, b.maxZ() - 5);
            case SOUTH -> new BlockPos(b.minX() + 3, y, b.minZ() + 5);
            case WEST -> new BlockPos(b.maxX() - 5, y, b.minZ() + 3);
            case EAST -> new BlockPos(b.minX() + 5, y, b.minZ() + 3);
            default -> null;
        };
    }

    static boolean withinReferences(ChunkPos origin, BlockPos point) {
        // Use the unwrapped piece chart. The target chunk can be across either seam.
        return Math.abs((point.getX() >> 4) - origin.x()) <= 8 && Math.abs((point.getZ() >> 4) - origin.z()) <= 8;
    }

    /** Vanilla skips the entire complex set once a valid start is present. */
    void install(ChunkGeneratorStructureState owner, StructureManager manager, ChunkAccess chunk) {
        if (owner != state || !start.getChunkPos().equals(chunk.getPos()) || !manager.shouldGenerateStructures()) return;
        var starts = chunk.getAllStarts();
        if (starts.containsKey(start.getStructure()) || starts.containsKey(bastion)) return;
        RingFortressLayout.install(manager, chunk, start);
    }
}
