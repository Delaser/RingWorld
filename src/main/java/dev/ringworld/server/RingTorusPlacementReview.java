package dev.ringworld.server;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingBlockCoordinates;
import dev.ringworld.world.RingGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Controlled placement of native Nether starts in a disposable single-player test world only. */
public final class RingTorusPlacementReview {
    private RingTorusPlacementReview() {}

    public static void verify(ServerLevel level) {
        RingGeometry ring = RingNether.geometry(level.getServer());
        if (ring == null || level.dimension() != Level.NETHER || !level.getServer().isSingleplayer()
                || !level.getServer().getWorldData().getLevelName().equals("Disposable Torus Railway")
                || !Boolean.getBoolean("ringworld.torusStructures") || !Boolean.getBoolean("ringworld.torusTrain"))
            throw new IllegalStateException("Requires isolated torus structure fixture");
        List<String> failed = new ArrayList<>();
        int index = 0;
        for (String id : List.of("fortress", "bastion_remnant", "ruined_portal_nether", "nether_fossil")) {
            try {
                check(level, ring, id, index);
            } catch (RuntimeException error) {
                RingWorldMod.LOGGER.error("[torus-structure] failed {}", id, error);
                failed.add(id);
            }
            index++;
        }
        if (!failed.isEmpty()) throw new IllegalStateException("Structure failures " + failed);
    }

    private static void check(ServerLevel world, RingGeometry ring, String id, int index) {
        var registry = world.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var structure = registry.get(ResourceLocation.fromNamespaceAndPath("minecraft", id));
        var source = world.getChunkSource();
        var generator = source.getGenerator();
        var manager = world.structureManager();
        var owner = new ChunkPos(0, 0);
        StructureStart generated = null;
        for (int attempt = 0; attempt < 48; attempt++) {
            generated = structure.generate(world.registryAccess(), generator, generator.getBiomeSource(),
                    source.randomState(), world.getStructureManager(), world.getSeed() + attempt,
                    owner, 0, world, biome -> true);
            if (generated.isValid()) break;
        }
        if (generated == null || !generated.isValid()) throw new IllegalStateException("No valid native start");
        var pieces = generated.getPieces();
        var sample = pieces.stream().map(StructurePiece::getBoundingBox)
                .max(Comparator.comparingInt(box -> box.getXSpan() * box.getZSpan())).orElseThrow();
        int y = 144 + index * 26;
        var center = sample.getCenter();
        for (var piece : pieces) piece.move(-center.getX(), y - center.getY(), -center.getZ());
        var start = new StructureStart(structure, owner, 0, new PiecesContainer(pieces));
        var home = world.getChunk(0, 0);
        manager.setStartForStructure(SectionPos.bottomOf(home), structure, start, home);
        // Some native templates deliberately write into multiple chunks on their first
        // placement call. Compare every owner before and after the entire placement.
        var snapshots = new java.util.LinkedHashMap<ChunkPos, int[]>();
        int touched = 0;
        int references = 0;
        for (int dx = -1; dx <= 0; dx++) for (int dz = -1; dz <= 0; dz++) {
            int cx = Math.floorMod(dx, ring.circumferenceChunks());
            int cz = ring.wrapChunkZ(dz);
            var chunk = world.getChunk(cx, cz);
            var cp = chunk.getPos();
            generator.createReferences(world, manager, chunk);
            if (!chunk.getReferencesForStructure(structure).contains(owner.toLong()))
                throw new IllegalStateException("Missing canonical reference in " + cp);
            var witness = RingBlockCoordinates.canonicalBlockPos(new BlockPos(dx, y, dz), ring);
            if (!manager.structureHasPieceAt(witness, start)
                    || manager.getStructureWithPieceAt(witness, structure) != start)
                throw new IllegalStateException("Piece lookup failed " + witness);
            references++;
            var before = new int[16 * 16 * 25];
            int i = 0;
            for (var p : BlockPos.betweenClosed(cp.getMinBlockX(), y - 12, cp.getMinBlockZ(),
                    cp.getMaxBlockX(), y + 12, cp.getMaxBlockZ())) before[i++] = net.minecraft.world.level.block.Block.getId(chunk.getBlockState(p));
            snapshots.put(cp, before);
        }
        for (ChunkPos cp : snapshots.keySet()) {
            BoundingBox area = new BoundingBox(cp.getMinBlockX(), 128, cp.getMinBlockZ(),
                    cp.getMaxBlockX(), 255, cp.getMaxBlockZ());
            start.placeInChunk(world, manager, generator, RandomSource.create(index + 12345L), area, cp);
        }
        for (ChunkPos cp : snapshots.keySet()) {
            var chunk = world.getChunk(cp.x, cp.z);
            var before = snapshots.get(cp);
            int i = 0;
            int changed = 0;
            for (var p : BlockPos.betweenClosed(cp.getMinBlockX(), y - 12, cp.getMinBlockZ(),
                    cp.getMaxBlockX(), y + 12, cp.getMaxBlockZ()))
                if (before[i++] != net.minecraft.world.level.block.Block.getId(chunk.getBlockState(p))) changed++;
            RingWorldMod.LOGGER.info("[torus-structure] {} owner={} target={} changed={}", id, owner, cp, changed);
            if (changed > 0) touched++;
        }
        RingWorldMod.LOGGER.info("[torus-structure] {} pieces={} references={} writtenQuadrants={}",
                id, pieces.size(), references, touched);
        if (touched != 4) throw new IllegalStateException("Not all quadrants changed");
    }
}
