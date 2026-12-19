package dev.ringworld.server;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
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
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.minecraft.world.level.levelgen.structure.structures.NetherFortressStructure;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/** One native Nether complex with a reachable blaze spawner, chosen before chunk workers start. */
final class RingFortress {
    private RingFortress() {}

    static final int LIMIT = 64;

    record Reservation(ChunkGeneratorStructureState state, Structure fortress, Structure bastion,
                       StructureStart start) {
        void install(ChunkGeneratorStructureState current, StructureManager manager, ChunkAccess chunk) {
            if (state != current || !start.getChunkPos().equals(chunk.getPos())
                    || !manager.shouldGenerateStructures()) return;
            SectionPos section = SectionPos.bottomOf(chunk);
            // Do not touch previously stored starts. Vanilla's own existing-start check then
            // skips this one complex and still processes every other structure set.
            var starts = chunk.getAllStarts();
            if (starts.containsKey(bastion) || starts.containsKey(fortress)) return;
            manager.setStartForStructure(section, fortress, start, chunk);
        }
    }

    static Reservation plan(ServerLevel world, RingGeometry ring) {
        var source = world.getChunkSource();
        var state = source.getGeneratorState();
        for (var holder : state.possibleStructureSets()) {
            if (!holder.is(BuiltinStructureSets.NETHER_COMPLEXES)) continue;
            var set = holder.value();
            if (!(set.placement() instanceof RandomSpreadStructurePlacement placement)) return null;
            var entries = set.structures();
            if (entries.size() != 2 || placement.spacing() <= 0) return null;
            var primary = entries.stream().filter(e -> e.structure().is(BuiltinStructures.FORTRESS))
                    .findFirst().orElse(null);
            if (primary == null || !(primary.structure().value() instanceof NetherFortressStructure fortress)) return null;
            Structure bastion = entries.stream().filter(e -> e.structure().is(BuiltinStructures.BASTION_REMNANT))
                    .map(e -> e.structure().value()).findFirst().orElse(null);
            if (!(bastion instanceof JigsawStructure)) return null;
            long seed = state.getLevelSeed();
            List<Candidate> slots = new ArrayList<>();
            int total = entries.stream().mapToInt(StructureSet.StructureSelectionEntry::weight).sum();
            int before = entries.get(0) == primary ? 0 : entries.get(0).weight();
            int visited = 0;
            // One potential start per vanilla grid cell. Never inspect a live chunk.
            for (int x = 0; x < ring.circumferenceChunks() && visited < LIMIT; x += placement.spacing()) {
                for (int z = 0; z < ring.widthChunks() && visited < LIMIT; z += placement.spacing()) {
                    visited++;
                    ChunkPos p = placement.getPotentialStructureChunk(seed, x, z);
                    if (p.x < 0 || p.z < 0 || p.x >= ring.circumferenceChunks() || p.z >= ring.widthChunks()
                            || !placement.isStructureChunk(state, p.x, p.z)) continue;
                    slots.add(new Candidate(p, wins(seed, p, before, primary.weight(), total)));
                }
            }
            var generator = source.getGenerator();
            Reservation reservation = choose(slots, seed, pos -> {
                // A failed first draw lets vanilla retry the other entry. Resolve only the
                // start stub, including its true biome, without expanding the jigsaw pieces.
                var context = new Structure.GenerationContext(world.registryAccess(), generator,
                        generator.getBiomeSource(), state.randomState(), world.getStructureManager(),
                        seed, pos, world, bastion.biomes()::contains);
                return bastion.findValidGenerationPoint(context).isPresent();
            }, (pos, layoutSeed) -> {
                StructureStart start = fortress.generate(world.registryAccess(), generator, generator.getBiomeSource(),
                        state.randomState(), world.getStructureManager(), layoutSeed, pos, 0, world,
                        fortress.biomes()::contains);
                if (!start.isValid()) return null;
                for (var piece : start.getPieces()) {
                    if (piece.getType() != StructurePieceType.NETHER_FORTRESS_MONSTER_THRONE) continue;
                    var point = spawner(piece.getBoundingBox(), piece.getOrientation());
                    if (point == null || world.isOutsideBuildHeight(point)
                            || !withinReferences(pos, point)) continue;
                    RingWorldMod.LOGGER.info("[torus] fortress reserved at {},{} blaze {},{},{} layout seed {}",
                            pos.x, pos.z, ring.wrapBlockX(point.getX()), point.getY(),
                            ring.wrapBlockZ(point.getZ()), layoutSeed);
                    return new Reservation(state, fortress, bastion, start);
                }
                return null;
            });
            if (reservation == null) {
                RingWorldMod.LOGGER.warn("[torus] no eligible native fortress with a blaze spawner in {} sites",
                        slots.size());
            }
            return reservation;
        }
        // A data pack can remove or replace Nether complexes. Never invent a structure for it.
        return null;
    }

    record Candidate(ChunkPos position, boolean fortressFirst) {}

    static boolean wins(long seed, ChunkPos pos, int before, int weight, int total) {
        var random = new WorldgenRandom(new LegacyRandomSource(0L));
        random.setLargeFeatureSeed(seed, pos.x, pos.z);
        int draw = random.nextInt(total);
        return draw >= before && draw - before < weight;
    }

    static <T> T choose(List<Candidate> slots, long seed, Predicate<ChunkPos> viableBastion,
                        BiFunction<ChunkPos, Long, T> generate) {
        if (slots.isEmpty()) return null;
        for (Candidate candidate : slots) {
            if (!candidate.fortressFirst()) continue;
            T result = generate.apply(candidate.position(), seed);
            if (result != null) return result;
        }
        List<ChunkPos> bastions = new ArrayList<>();
        for (Candidate candidate : slots) {
            if (candidate.fortressFirst()) continue;
            ChunkPos pos = candidate.position();
            if (viableBastion.test(pos)) {
                bastions.add(pos);
                continue;
            }
            T result = generate.apply(pos, seed);
            if (result != null) return result;
        }
        for (ChunkPos pos : bastions) {
            T result = generate.apply(pos, seed);
            if (result != null) return result;
        }
        // The first spread cell is bounded by the placement spacing. Verify this fixed layout
        // bank over every origin in the vanilla 27 by 27 cell on each supported game ABI.
        for (long layout = 0; layout < LIMIT; layout++) {
            T result = generate.apply(slots.get(0).position(), layout);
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
        return Math.abs((point.getX() >> 4) - origin.x) <= 8 && Math.abs((point.getZ() >> 4) - origin.z) <= 8;
    }
}
