package io.github.nidaba.skyforge.neoforge1211;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Two-boot acceptance fixture only. Never restore experimental blocks to the live level. */
final class SkyforgeClusterWaterCheckpoint {
    private static final String NAME = "skyforge_trial_water_v1";
    private static final com.mojang.serialization.Codec<PalettedContainer<BlockState>> STATES =
            PalettedContainer.codecRW(Block.BLOCK_STATE_REGISTRY, BlockState.CODEC,
                    PalettedContainer.Strategy.SECTION_STATES, Blocks.AIR.defaultBlockState());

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

    private static Path directory(ServerLevel level) {
        return level.getServer().getWorldPath(new LevelResource(NAME));
    }

    private static RegionFile open(ServerLevel level, Path path) throws IOException {
        return new RegionFile(new RegionStorageInfo(NAME, level.dimension(), "trial"),
                path, directory(level), true);
    }

    private static List<BlockState> palette(ServerLevel level, CompoundTag tag) {
        var states = tag.getList("states", Tag.TAG_COMPOUND);
        var palette = new ArrayList<BlockState>();
        for (int j = 0; j < states.size(); j++)
            palette.add(NbtUtils.readBlockState(level.registryAccess().lookupOrThrow(Registries.BLOCK),
                    states.getCompound(j)));
        return palette;
    }

    static void stage(ServerLevel level, List<CompoundTag> snapshots) {
        try {
            var dir = Files.createDirectory(directory(level));
            var groups = new HashMap<Path, List<CompoundTag>>();
            for (var tag : snapshots) {
                var pos = new ChunkPos(tag.getLong("chunk"));
                var path = dir.resolve("r." + pos.getRegionX() + "." + pos.getRegionZ() + ".mca");
                groups.computeIfAbsent(path, ignored -> new ArrayList<>()).add(tag);
            }
            for (var group : groups.entrySet()) try (var region = open(level, group.getKey())) {
                for (var tag : group.getValue()) {
                    var pos = new ChunkPos(tag.getLong("chunk"));
                    var copy = new ProtoChunk(pos, UpgradeData.EMPTY, level,
                            level.registryAccess().registryOrThrow(Registries.BIOME), null);
                    var palette = palette(level, tag);
                    long[] keys = tag.getLongArray("positions");
                    int[] partial = tag.getIntArray("partial");
                    for (int j = 0; j < keys.length; j++)
                        copy.setBlockState(BlockPos.of(keys[j]), palette.get(partial[j]), false);
                    var chunk = ChunkSerializer.write(level, copy);
                    // The journal has no progress cursor or copy of the edited states.
                    tag.remove("partial");
                    tag.putInt("version", 1);
                    tag.putLong("seed", level.getSeed());
                    chunk.put(NAME, tag);
                    try (var out = region.getChunkDataOutputStream(pos)) { NbtIo.write(chunk, out); }
                }
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    static boolean matches(CompoundTag chunk, ChunkPos pos, long seed) {
        var journal = chunk.getCompound(NAME);
        return journal.getInt("version") == 1 && journal.contains("seed", Tag.TAG_LONG)
                && journal.getLong("seed") == seed && journal.contains("chunk", Tag.TAG_LONG)
                && journal.getLong("chunk") == pos.toLong() && !journal.contains("partial")
                && journal.contains("plan", Tag.TAG_LONG_ARRAY) && journal.contains("positions", Tag.TAG_LONG_ARRAY)
                && journal.contains("original", Tag.TAG_INT_ARRAY) && journal.contains("states", Tag.TAG_LIST)
                && chunk.contains("sections", Tag.TAG_LIST) && chunk.contains("xPos", Tag.TAG_INT)
                && chunk.contains("zPos", Tag.TAG_INT) && chunk.getInt("xPos") == pos.x && chunk.getInt("zPos") == pos.z;
    }

    // Read native section palettes directly. Deserializing a synthetic chunk into the
    // overworld would involve its live POI and lighting services.
    private static List<CompoundTag> readChunks(ServerLevel level) {
        var chunks = new ArrayList<CompoundTag>();
        try (var paths = Files.newDirectoryStream(directory(level), "r.*.*.mca")) {
            for (var path : paths) try (var region = open(level, path)) {
                var parts = path.getFileName().toString().split("[.]");
                int x = Integer.parseInt(parts[1]) * 32, z = Integer.parseInt(parts[2]) * 32;
                for (int i = 0; i < 1024; i++) {
                    var pos = new ChunkPos(x + (i & 31), z + (i >> 5));
                    if (!region.hasChunk(pos)) continue;
                    try (var in = region.getChunkDataInputStream(pos)) {
                        if (in == null) throw new IllegalStateException("Unreadable trial chunk " + pos);
                        var chunk = NbtIo.read(in);
                        if (!matches(chunk, pos, level.getSeed()))
                            throw new IllegalStateException("Wrong water journal " + pos);
                        chunks.add(chunk);
                    }
                }
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        return chunks;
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
        var chunks = readChunks(level);
        if (chunks.isEmpty()) throw new IllegalStateException("Missing trial chunks");
        int restored = 0, retried = 0;
        int sparse = 0, conflicts = 0;
        int untouched = 0, partial = 0, complete = 0;
        var seen = new HashSet<Long>();
        for (var chunk : chunks) {
            var tag = chunk.getCompound(NAME);
            var pos = new ChunkPos(tag.getLong("chunk"));
            if (!seen.add(pos.toLong())) throw new IllegalStateException("Repeated water checkpoint");
            var copy = new ProtoChunk(pos, UpgradeData.EMPTY, level,
                    level.registryAccess().registryOrThrow(Registries.BIOME), null);
            var palette = palette(level, tag);
            var sections = chunk.getList("sections", Tag.TAG_COMPOUND);
            var blocks = new HashMap<Integer, PalettedContainer<BlockState>>();
            for (int j = 0; j < sections.size(); j++) {
                var section = sections.getCompound(j);
                if (section.contains("block_states"))
                    blocks.put((int) section.getByte("Y"),
                            STATES.parse(NbtOps.INSTANCE, section.getCompound("block_states")).getOrThrow());
            }
            long[] keys = tag.getLongArray("positions");
            int[] before = tag.getIntArray("original");
            if (before.length != keys.length)
                throw new IllegalStateException("Truncated trial snapshot");
            var original = new HashMap<BlockPos, BlockState>();
            for (int j = 0; j < keys.length; j++) {
                var p = BlockPos.of(keys[j]);
                var state = palette.get(before[j]);
                if (!new ChunkPos(p).equals(pos) || level.isOutsideBuildHeight(p)
                        || !SkyforgeClusterGeology.host(state) || original.put(p, state) != null)
                    throw new IllegalStateException("Invalid trial rock " + p);
                var section = blocks.get(p.getY() >> 4);
                if (section == null) throw new IllegalStateException("Missing trial section " + p);
                copy.setBlockState(p, section.get(p.getX() & 15, p.getY() & 15, p.getZ() & 15), false);
            }
            var plan = java.util.Arrays.stream(tag.getLongArray("plan")).mapToObj(BlockPos::of).toList();
            var unique = new HashSet<BlockPos>();
            int stop = SkyforgeClusterWaterTrial.checkpointSize(pos, plan.size());
            if (!plan.isEmpty()) {
                if (stop == 0) untouched++;
                else if (stop == plan.size()) complete++;
                else partial++;
            }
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
                if (count != (plan.size() + 1) / 2) throw new IllegalStateException("Sparse recovery mismatch");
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
                "checkpointSparse", sparse, "checkpointConflicts", conflicts, "checkpointUntouched", untouched,
                "checkpointPartial", partial, "checkpointComplete", complete));
    }
}
