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
    private record Result(List<BlockPos> placed, int rim, int shell, int conflict, int restored) {}

    SkyforgeClusterWaterTrial(Set<BlockPos> water) {
        for (var p : water) batches.computeIfAbsent(ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4),
                ignored -> new ArrayList<>()).add(p);
    }

    static boolean local(BlockPos p) {
        return SkyforgeClusterEarlyCave.interior(p.getX() & 15)
                && SkyforgeClusterEarlyCave.interior(p.getZ() & 15);
    }

    static boolean enclosed(BlockPos p, Predicate<BlockPos> rock, Set<BlockPos> air) {
        return local(p) && SkyforgeClusterCave.buffered(p, q -> !air.contains(q) && rock.test(q));
    }

    void inspect(ServerLevel level, ChunkAccess source, SkyforgeClusterGround ground, Set<BlockPos> air) {
        long key = source.getPos().toLong();
        var batch = batches.get(key);
        if (batch == null) return;
        var copy = new ProtoChunk(source.getPos(), UpgradeData.EMPTY, source.getHeightAccessorForGeneration(),
                level.registryAccess().registryOrThrow(Registries.BIOME), null);
        var original = new HashMap<BlockPos, BlockState>();
        var eligible = new ArrayList<BlockPos>();
        int rim = 0, shell = 0, conflict = 0;
        for (var p : batch) {
            if (!local(p)) { rim++; continue; }
            if (!enclosed(p, ground::buriedRock, air)) { shell++; continue; }
            if (!enclosed(p, q -> SkyforgeClusterGeology.host(source.getBlockState(q)), air)) {
                conflict++;
                continue;
            }
            eligible.add(p);
            original.put(p, source.getBlockState(p));
            for (var d : Direction.values()) {
                var face = p.relative(d);
                original.putIfAbsent(face, source.getBlockState(face));
            }
        }
        original.forEach((p, state) -> copy.setBlockState(p, state, false));
        int stop = (eligible.size() + 1) / 2;
        try {
            for (int i = 0; i < stop; i++) write(copy, eligible.get(i));
            verifyFaces(copy, eligible, stop);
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
        if (results.putIfAbsent(key, new Result(eligible, rim, shell, conflict, stop)) != null)
            throw new IllegalStateException("Duplicate trial chunk " + key);
    }

    private static void write(ProtoChunk copy, BlockPos p) {
        copy.setBlockState(p, Blocks.WATER.defaultBlockState(), false);
        if (!copy.getBlockState(p).is(Blocks.WATER) || !copy.getFluidState(p).isSource())
            throw new IllegalStateException("Missing trial source " + p);
    }

    private static void verifyFaces(ProtoChunk copy, List<BlockPos> sources, int count) {
        for (int i = 0; i < count; i++) for (var d : Direction.values()) {
            var state = copy.getBlockState(sources.get(i).relative(d));
            if (!SkyforgeClusterGeology.host(state) && !state.is(Blocks.WATER))
                throw new IllegalStateException("Exposed trial source " + sources.get(i));
        }
    }

    void compare(Set<BlockPos> actual) {
        int placed = 0, rim = 0, shell = 0, conflict = 0, restored = 0;
        if (!results.keySet().equals(batches.keySet())) throw new IllegalStateException("Missing trial chunks");
        for (var r : results.values()) {
            if (!actual.containsAll(r.placed)) throw new IllegalStateException("Trial source outside final pool");
            placed += r.placed.size();
            rim += r.rim;
            shell += r.shell;
            conflict += r.conflict;
            restored += r.restored;
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("trialSources", placed, "trialChunks", results.size(),
                "trialRim", rim, "trialShell", shell, "trialConflict", conflict, "trialRestored", restored));
    }
}
