package io.github.nidaba.skyforge.neoforge1211;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;

/** Acceptance only. Exercise isolated source writes without publishing a fluid or tick. */
final class SkyforgeClusterWaterTrial {
    private final Map<Long, List<BlockPos>> batches = new HashMap<>();
    private final Map<Long, Result> results = new ConcurrentHashMap<>();
    private final Map<Long, net.minecraft.nbt.CompoundTag> checkpoints = new ConcurrentHashMap<>();

    void stage(ServerLevel level) {
        if (!checkpoints.keySet().equals(batches.keySet())) throw new IllegalStateException("Missing water snapshot");
        SkyforgeClusterWaterCheckpoint.stage(level, List.copyOf(checkpoints.values()));
        checkpoints.clear();
    }
    private record Result(List<BlockPos> placed, int rim, int shell, int conflict, int restored,
                          int extended, int incomplete) {}

    SkyforgeClusterWaterTrial(Set<BlockPos> water) {
        for (var p : water) batches.computeIfAbsent(ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4),
                ignored -> new ArrayList<>()).add(p);
    }

    static boolean local(BlockPos p) {
        return SkyforgeClusterEarlyCave.interior(p.getX() & 15)
                && SkyforgeClusterEarlyCave.interior(p.getZ() & 15);
    }

    static boolean enclosed(BlockPos p, Predicate<BlockPos> rock, Set<BlockPos> air) {
        return localFaces(p) && SkyforgeClusterCave.buffered(p, q -> !air.contains(q) && rock.test(q));
    }

    static boolean localFaces(BlockPos p) {
        int x = p.getX() & 15, z = p.getZ() & 15;
        return x > 0 && x < 15 && z > 0 && z < 15;
    }

    void inspect(ServerLevel level, ChunkAccess source, SkyforgeClusterGround[] ring, Set<BlockPos> air) {
        long key = source.getPos().toLong();
        var batch = batches.get(key);
        if (batch == null) return;
        var copy = new ProtoChunk(source.getPos(), UpgradeData.EMPTY, source.getHeightAccessorForGeneration(),
                level.registryAccess().registryOrThrow(Registries.BIOME), null);
        var original = new HashMap<BlockPos, BlockState>();
        var eligible = new ArrayList<BlockPos>();
        int rim = 0, shell = 0, conflict = 0, extended = 0, incomplete = 0;
        var pos = source.getPos();
        // Neighbor masks describe rock before carving, not a guarantee about later air.
        // Never read adjacent live chunks. Keep all six immediate faces local.
        Predicate<BlockPos> rock = q -> {
            int dx = (q.getX() >> 4) - pos.x, dz = (q.getZ() >> 4) - pos.z;
            var neighbor = ring[4 + dx + 3 * dz];
            return neighbor != null && neighbor.buriedRock(q);
        };
        for (var p : batch) {
            if (!localFaces(p)) { rim++; continue; }
            if (!enclosed(p, rock, air)) {
                if (local(p)) shell++;
                else incomplete++;
                continue;
            }
            if (!SkyforgeClusterCave.buffered(p, q -> (q.getX() >> 4) != pos.x || (q.getZ() >> 4) != pos.z
                    || SkyforgeClusterGeology.host(source.getBlockState(q)))) {
                conflict++;
                continue;
            }
            if (!local(p)) extended++;
            eligible.add(p);
            original.put(p, source.getBlockState(p));
            for (var d : Direction.values()) {
                var face = p.relative(d);
                original.putIfAbsent(face, source.getBlockState(face));
            }
        }
        original.forEach((p, state) -> copy.setBlockState(p, state, false));
        int stop = checkpointSize(pos, eligible.size());
        try {
            for (int i = 0; i < stop; i++) write(copy, eligible.get(i));
            verifyFaces(copy, eligible, stop);
            checkpoints.put(key, SkyforgeClusterWaterCheckpoint.capture(copy, original, eligible));
        } finally {
            for (int i = stop - 1; i >= 0; i--) {
                var p = eligible.get(i);
                copy.setBlockState(p, original.get(p), false);
            }
        }
        original.forEach((p, state) -> {
            if (copy.getBlockState(p) != state) throw new IllegalStateException("Trial rollback at " + p);
        });
        for (var p : eligible) write(copy, p);
        verifyFaces(copy, eligible, eligible.size());
        if (results.putIfAbsent(key, new Result(eligible, rim, shell, conflict, stop, extended, incomplete)) != null)
            throw new IllegalStateException("Duplicate trial chunk " + key);
    }

    // Model different save progress in adjacent chunks. Used only to create and
    // independently check the fixture. Recovery derives edits from block states.
    static int checkpointSize(ChunkPos pos, int size) {
        return switch (Math.floorMod(pos.x + pos.z, 3)) {
            case 0 -> 0;
            case 1 -> (size + 1) / 2;
            default -> size;
        };
    }

    static void write(ProtoChunk copy, BlockPos p) {
        copy.setBlockState(p, Blocks.WATER.defaultBlockState(), false);
        if (!copy.getBlockState(p).is(Blocks.WATER) || !copy.getFluidState(p).isSource())
            throw new IllegalStateException("Missing trial source " + p);
    }

    static void verifyFaces(ProtoChunk copy, List<BlockPos> sources, int count) {
        for (int i = 0; i < count; i++) for (var d : Direction.values()) {
            var state = copy.getBlockState(sources.get(i).relative(d));
            if (!SkyforgeClusterGeology.host(state) && !state.is(Blocks.WATER))
                throw new IllegalStateException("Exposed trial source " + sources.get(i));
        }
    }

    void compare(Set<BlockPos> actual) {
        int placed = 0, rim = 0, shell = 0, conflict = 0, restored = 0;
        int extended = 0, incomplete = 0;
        if (!results.keySet().equals(batches.keySet())) throw new IllegalStateException("Missing trial chunks");
        for (var r : results.values()) {
            if (!actual.containsAll(r.placed)) throw new IllegalStateException("Trial source outside final pool");
            placed += r.placed.size();
            rim += r.rim;
            shell += r.shell;
            conflict += r.conflict;
            restored += r.restored;
            extended += r.extended;
            incomplete += r.incomplete;
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("trialSources", placed, "trialChunks", results.size(),
                "trialRim", rim, "trialShell", shell, "trialConflict", conflict, "trialRestored", restored,
                "trialExtended", extended, "trialIncomplete", incomplete));
    }
}
