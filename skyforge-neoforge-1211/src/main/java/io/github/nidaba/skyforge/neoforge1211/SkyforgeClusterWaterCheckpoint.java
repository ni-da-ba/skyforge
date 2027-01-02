package io.github.nidaba.skyforge.neoforge1211;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.saveddata.SavedData;

/** Two-boot acceptance fixture only. Never restore experimental blocks to the live level. */
final class SkyforgeClusterWaterCheckpoint extends SavedData {
    private static final String NAME = "skyforge_trial_water_v1";
    private static final Factory<SkyforgeClusterWaterCheckpoint> FACTORY =
            new Factory<>(SkyforgeClusterWaterCheckpoint::new, SkyforgeClusterWaterCheckpoint::load);
    private final ListTag chunks = new ListTag();
    private long seed;
    private boolean loaded;

    static CompoundTag capture(ProtoChunk copy, Map<BlockPos, BlockState> original, List<BlockPos> plan) {
        var tag = new CompoundTag();
        tag.putLong("chunk", copy.getPos().toLong());
        tag.putLongArray("plan", plan.stream().mapToLong(BlockPos::asLong).toArray());
        var palette = new ArrayList<BlockState>();
        long[] positions = new long[original.size()];
        int[] before = new int[positions.length], partial = new int[positions.length];
        int i = 0;
        for (var e : original.entrySet()) {
            var state = copy.getBlockState(e.getKey());
            if (!palette.contains(e.getValue())) palette.add(e.getValue());
            if (!palette.contains(state)) palette.add(state);
            positions[i] = e.getKey().asLong();
            before[i] = palette.indexOf(e.getValue());
            partial[i++] = palette.indexOf(state);
        }
        var states = new ListTag();
        palette.forEach(s -> states.add(NbtUtils.writeBlockState(s)));
        tag.put("states", states);
        tag.putLongArray("positions", positions);
        tag.putIntArray("original", before);
        tag.putIntArray("partial", partial);
        return tag;
    }

    static void stage(ServerLevel level, List<CompoundTag> snapshots) {
        var data = level.getDataStorage().computeIfAbsent(FACTORY, NAME);
        if (data.loaded || !data.chunks.isEmpty()) throw new IllegalStateException("Stale water checkpoint");
        data.seed = level.getSeed();
        data.chunks.addAll(snapshots);
        data.setDirty();
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLong("seed", seed);
        tag.put("chunks", chunks.copy());
        return tag;
    }

    private static SkyforgeClusterWaterCheckpoint load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new SkyforgeClusterWaterCheckpoint();
        data.seed = tag.getLong("seed");
        data.chunks.addAll(tag.getList("chunks", Tag.TAG_COMPOUND));
        data.loaded = true;
        return data;
    }

    // Only an unpublished trial chunk with a complete, matching plan may use this.
    // Infer applied edits from the saved blocks. A separately saved cursor can be stale.
    static <T> Set<BlockPos> applied(Map<BlockPos, T> original, Set<BlockPos> plan,
                                     java.util.function.Function<BlockPos, T> read, T source) {
        if (!original.keySet().containsAll(plan)) throw new IllegalStateException("Missing original block");
        var written = new HashSet<BlockPos>();
        for (var e : original.entrySet()) {
            var current = read.apply(e.getKey());
            if (e.getValue().equals(current)) continue;
            if (!plan.contains(e.getKey()) || !source.equals(current))
                throw new IllegalStateException("Conflicting trial block " + e.getKey());
            written.add(e.getKey());
        }
        return written;
    }

    private static int restore(ProtoChunk copy, Map<BlockPos, BlockState> original, Set<BlockPos> plan) {
        var written = applied(original, plan, copy::getBlockState, Blocks.WATER.defaultBlockState());
        for (var p : written) copy.setBlockState(p, original.get(p), false);
        for (var e : original.entrySet()) if (copy.getBlockState(e.getKey()) != e.getValue())
            throw new IllegalStateException("Reopen rollback failed at " + e.getKey());
        return written.size();
    }

    static void reopen(ServerLevel level) {
        var data = level.getDataStorage().computeIfAbsent(FACTORY, NAME);
        if (!data.loaded || data.seed != level.getSeed() || data.chunks.isEmpty())
            throw new IllegalStateException("Missing or foreign water checkpoint");
        int restored = 0, retried = 0;
        int sparse = 0, conflicts = 0;
        var seen = new HashSet<Long>();
        for (int i = 0; i < data.chunks.size(); i++) {
            var tag = data.chunks.getCompound(i);
            var pos = new ChunkPos(tag.getLong("chunk"));
            if (!seen.add(pos.toLong())) throw new IllegalStateException("Repeated water checkpoint");
            var copy = new ProtoChunk(pos, UpgradeData.EMPTY, level,
                    level.registryAccess().registryOrThrow(Registries.BIOME), null);
            var states = tag.getList("states", Tag.TAG_COMPOUND);
            var palette = new ArrayList<BlockState>();
            for (int j = 0; j < states.size(); j++)
                palette.add(NbtUtils.readBlockState(level.registryAccess().lookupOrThrow(Registries.BLOCK),
                        states.getCompound(j)));
            long[] keys = tag.getLongArray("positions");
            int[] before = tag.getIntArray("original"), partial = tag.getIntArray("partial");
            if (before.length != keys.length || partial.length != keys.length)
                throw new IllegalStateException("Truncated trial snapshot");
            var original = new HashMap<BlockPos, BlockState>();
            for (int j = 0; j < keys.length; j++) {
                var p = BlockPos.of(keys[j]);
                var state = palette.get(before[j]);
                if (!new ChunkPos(p).equals(pos) || level.isOutsideBuildHeight(p)
                        || !SkyforgeClusterGeology.host(state) || original.put(p, state) != null)
                    throw new IllegalStateException("Invalid trial rock " + p);
                copy.setBlockState(p, palette.get(partial[j]), false);
            }
            var plan = java.util.Arrays.stream(tag.getLongArray("plan")).mapToObj(BlockPos::of).toList();
            var unique = new HashSet<BlockPos>();
            int stop = (plan.size() + 1) / 2;
            for (var p : plan) {
                if (!unique.add(p) || !original.containsKey(p) || !SkyforgeClusterWaterTrial.localFaces(p))
                    throw new IllegalStateException("Invalid trial target " + p);
                for (var d : Direction.values()) if (!original.containsKey(p.relative(d)))
                    throw new IllegalStateException("Incomplete trial face " + p);
                var live = level.getChunkSource().getChunkNow(pos.x, pos.z);
                if (live == null || !live.getBlockState(p).is(Blocks.WATER) || !live.getFluidState(p).isSource())
                    throw new IllegalStateException("Trial differs from reopened pool " + p);
            }
            var written = Set.copyOf(plan.subList(0, stop));
            for (var e : original.entrySet()) {
                var expected = written.contains(e.getKey()) ? Blocks.WATER.defaultBlockState() : e.getValue();
                if (copy.getBlockState(e.getKey()) != expected)
                    throw new IllegalStateException("Unexpected partial state at " + e.getKey());
            }
            SkyforgeClusterWaterTrial.verifyFaces(copy, plan, stop);
            if (restore(copy, original, unique) != stop || restore(copy, original, unique) != 0)
                throw new IllegalStateException("Partial recovery was not idempotent");
            // Simulate a non-prefix subset and an unexpected edit. Reject the entire
            // batch before touching any of its other sources.
            if (!plan.isEmpty()) {
                for (int j = 0; j < plan.size(); j += 2) SkyforgeClusterWaterTrial.write(copy, plan.get(j));
                var target = plan.getFirst();
                copy.setBlockState(target, Blocks.GLASS.defaultBlockState(), false);
                boolean refused = false;
                try {
                    applied(original, unique, copy::getBlockState, Blocks.WATER.defaultBlockState());
                } catch (IllegalStateException expected) {
                    refused = true;
                }
                if (!refused || !copy.getBlockState(target).is(Blocks.GLASS))
                    throw new IllegalStateException("Conflict accepted");
                conflicts++;
                SkyforgeClusterWaterTrial.write(copy, target);
                int count = restore(copy, original, unique);
                if (count != stop) throw new IllegalStateException("Sparse recovery mismatch");
                sparse += count;
            }
            for (var p : plan) SkyforgeClusterWaterTrial.write(copy, p);
            SkyforgeClusterWaterTrial.verifyFaces(copy, plan, plan.size());
            if (restore(copy, original, unique) != plan.size())
                throw new IllegalStateException("Full recovery mismatch");
            restored += stop;
            retried += plan.size();
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("checkpointChunks", seen.size(),
                "checkpointRestored", restored, "checkpointRetried", retried,
                "checkpointSparse", sparse, "checkpointConflicts", conflicts));
    }
}
