package io.github.nidaba.skyforge.neoforge1211;

import io.github.nidaba.skyforge.world.SkyIslandWorldVolume;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;

/** Fresh hub members only. A single rigid translation keeps native vertical runs intact. */
final class SkyforgeClusterHubCaves {
    private static final int WIDTH = 10;
    private static final int MEMBER_LIMIT = 16384;
    private static final int MAX_SYSTEMS = 4;
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private final Map<String, Search> searches = new HashMap<>();
    private final Map<String, Set<BlockPos>> passages = new HashMap<>();

    static boolean inWindow(ChunkPos pos, int x, int z) {
        int dx = pos.x - (x >> 4), dz = pos.z - (z >> 4);
        return dx >= -WIDTH / 2 && dx < WIDTH / 2 && dz >= -WIDTH / 2 && dz < WIDTH / 2;
    }

    // No tickets or retained level/chunk references. A missing fresh sample
    // on reopen never authorizes excavation in an existing save.
    void begin(String label, SkyIslandWorldVolume volume) {
        searches.put(label, new Search(volume));
    }

    boolean ready(ServerLevel level, SkyforgeClusterLake lake, String label, Set<Long> keys) {
        var search = searches.get(label);
        if (search == null) return true;
        if (search.footprint == null) search.footprint = Set.copyOf(keys);
        if (!search.advance(level, lake)) return false;
        searches.remove(label);
        if (SkyforgeAutomatedAcceptanceHarness.serverMode())
            System.out.println("Native cave selection " + label + " cells=" + search.best.size());
        if (!search.best.isEmpty() && search.commit(level, lake)) {
            passages.put(label, Set.copyOf(search.best));
            lake.setDirty();
        }
        return true;
    }

    // Rank entire connected components before spending the island budget.
    // Keep smaller native neighbours without requiring artificial links between them.
    static final class Networks {
        private record SystemPatch(Set<BlockPos> air, SkyforgeClusterCaveRoute route) {}
        private final java.util.List<SystemPatch> ranked = new java.util.ArrayList<>();

        void consider(Set<BlockPos> patch) {
            if (patch.size() < 96) return;
            var route = SkyforgeClusterCaveRoute.best(patch);
            if (route.span() < 12 || route.floorCells() < 24) return;
            int i = 0;
            while (i < ranked.size() && !route.betterThan(ranked.get(i).route())) i++;
            ranked.add(i, new SystemPatch(patch, route));
        }

        Set<BlockPos> select() {
            var selected = new LinkedHashSet<BlockPos>();
            int count = 0;
            for (var patch : ranked) {
                if (selected.isEmpty() && patch.air().size() > MEMBER_LIMIT) {
                    var frontier = new LinkedHashSet<BlockPos>();
                    frontier.add(patch.route().start());
                    frontier.addAll(patch.air());
                    var bounded = SkyforgeClusterProviderPassage.take(frontier, MEMBER_LIMIT);
                    var route = SkyforgeClusterCaveRoute.best(bounded);
                    if (route.span() >= 12 && route.floorCells() >= 24) return bounded;
                    continue;
                }
                if (patch.air().size() + selected.size() > MEMBER_LIMIT) continue;
                selected.addAll(patch.air());
                if (++count == MAX_SYSTEMS) break;
            }
            return selected;
        }
    }

    private static final class Search {
        private final SkyIslandWorldVolume volume;
        private Set<Long> footprint;
        private final int x0, z0, water;
        private final Set<BlockPos> remaining = new LinkedHashSet<>();
        private Set<BlockPos> best = Set.of();
        private final Networks networks = new Networks();
        private int column;
        private int waits;

        Search(SkyIslandWorldVolume volume) {
            this.volume = volume;
            int ordinal = volume.id().groupOrdinal();
            x0 = (SkyforgeClusterSummits.centerX(ordinal) >> 4) - WIDTH / 2;
            z0 = (SkyforgeClusterSummits.centerZ(ordinal) >> 4) - WIDTH / 2;
            water = SkyforgeClusterSummits.water(ordinal);
        }

        private boolean solid(ServerLevel level, SkyforgeClusterLake lake, BlockPos p) {
            var pos = new ChunkPos(p);
            if (!footprint.contains(pos.toLong())) return false;
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(pos).orElse(null);
            if (ground == null || !ground.owns(volume.id(), p) || lake.contains(p)) return false;
            var chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk == null) return false;
            var state = chunk.getBlockState(p);
            return state.getFluidState().isEmpty() && !(state.getBlock() instanceof FallingBlock)
                    && state.isCollisionShapeFullBlock(chunk, p);
        }

        boolean advance(ServerLevel level, SkyforgeClusterLake lake) {
            // Don't let a transient unload truncate a component or its shell.
            for (int x = x0 - 1; x <= x0 + WIDTH; x++) {
                for (int z = z0 - 1; z <= z0 + WIDTH; z++) {
                    if (footprint.contains(ChunkPos.asLong(x, z))
                            && level.getChunkSource().getChunkNow(x, z) == null) {
                        if (SkyforgeAutomatedAcceptanceHarness.serverMode() && ++waits == 200)
                            throw new IllegalStateException("Missing cave proof chunk " + x + "," + z);
                        return false;
                    }
                }
            }
            long started = System.nanoTime();
            var checked = new HashMap<BlockPos, Boolean>();
            do {
                if (column < WIDTH * WIDTH * 256) {
                    int index = column >> 8;
                    var pos = new ChunkPos(x0 + index % WIDTH, z0 + index / WIDTH);
                    var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(pos).orElse(null);
                    if (!footprint.contains(pos.toLong()) || ground == null || ground.caveSample == null) {
                        column = (index + 1) * 256;
                        continue;
                    }
                    var chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
                    if (chunk == null) return false;
                    int until = column + 16;
                    for (; column < until; column++) {
                        SkyforgeClusterProviderPassage.collect(ground.caveSample, pos, column & 255,
                                water - ground.sourceWater, p -> ground.owns(volume.id(), p)
                                        && chunk.getBlockState(p).is(Blocks.STONE)
                                        && SkyforgeClusterCave.buffered(p, q ->
                                                checked.computeIfAbsent(q, key -> solid(level, lake, key))), remaining);
                    }
                } else if (!remaining.isEmpty()) {
                    networks.consider(SkyforgeClusterProviderPassage.take(remaining, Integer.MAX_VALUE));
                } else {
                    best = networks.select();
                    return true;
                }
            } while (System.nanoTime() - started < 3_000_000L);
            return false;
        }

        boolean commit(ServerLevel level, SkyforgeClusterLake lake) {
            var checked = new HashMap<BlockPos, Boolean>();
            for (var p : best) {
                if (!SkyforgeClusterCave.buffered(p, q -> checked.computeIfAbsent(q, key -> solid(level, lake, key)))
                        || !level.getBlockState(p).is(Blocks.STONE)
                        || SkyforgeNeoForge1211SurfaceStage.isSolidOwnedByOtherVolume(
                                volume.id(), p.getX(), p.getY(), p.getZ()).orElse(true)) return false;
            }
            var written = new HashSet<BlockPos>();
            try {
                for (var p : best) {
                    if (!level.setBlock(p, Blocks.CAVE_AIR.defaultBlockState(), FLAGS))
                        throw new IllegalStateException("Failed native passage write at " + p);
                    written.add(p);
                }
                return true;
            } catch (RuntimeException failure) {
                written.forEach(p -> level.setBlock(p, Blocks.STONE.defaultBlockState(), FLAGS));
                throw failure;
            }
        }
    }

    void save(CompoundTag tag) {
        passages.forEach((label, air) -> tag.putLongArray(label + "NativePassage",
                air.stream().mapToLong(BlockPos::asLong).sorted().toArray()));
    }

    void restore(CompoundTag tag, String label, SkyIslandWorldVolume volume, Set<Long> water) {
        long[] keys = tag.getLongArray(label + "NativePassage");
        if (keys.length == 0) return;
        if (!SkyforgeClusterSummits.hub() || keys.length > MEMBER_LIMIT)
            throw new IllegalStateException("Invalid native passage size");
        var air = new HashSet<BlockPos>();
        for (long key : keys) {
            var p = BlockPos.of(key);
            if (!volume.bounds().contains(p.getX(), p.getY(), p.getZ()) || water.contains(key) || !air.add(p))
                throw new IllegalStateException("Invalid native passage cell " + p);
        }
        systems(air);
        passages.put(label, Set.copyOf(air));
    }

    static int systems(Set<BlockPos> air) {
        var remaining = new LinkedHashSet<>(air);
        int count = 0;
        while (!remaining.isEmpty()) {
            var patch = SkyforgeClusterProviderPassage.take(remaining, MEMBER_LIMIT);
            var route = SkyforgeClusterCaveRoute.best(patch);
            if (++count > MAX_SYSTEMS || route.span() < 12 || route.floorCells() < 24)
                throw new IllegalStateException("Invalid native passage network");
        }
        return count;
    }

    void verify(ServerLevel level, SkyforgeClusterLake lake, String label) {
        var air = passages.getOrDefault(label, Set.of());
        if (air.isEmpty()) return;
        for (var p : air) {
            if (!SkyforgeClusterCave.buffered(p, q -> {
                var chunk = level.getChunkSource().getChunkNow(q.getX() >> 4, q.getZ() >> 4);
                if (chunk == null || lake.contains(q)) return false;
                var state = chunk.getBlockState(q);
                return air.contains(q) ? state.isAir()
                        : state.getFluidState().isEmpty() && state.isCollisionShapeFullBlock(chunk, q);
            })) throw new IllegalStateException("Lost native passage shell at " + p);
        }
        var route = SkyforgeClusterCaveRoute.best(air);
        if (route.span() < 12 || route.floorCells() < 24) throw new IllegalStateException("Lost native floor route");
        String prefix = label + "Passage";
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(prefix + "Cells", air.size(),
                prefix + "Systems", systems(air),
                prefix + "Walk", SkyforgeClusterCaveRoute.distance(air, route.start(), route.end()),
                prefix + "Start", route.start().toShortString(), prefix + "End", route.end().toShortString(),
                prefix + "Span", route.span(), prefix + "Floors", route.floorCells(),
                prefix + "Hash", java.util.Arrays.hashCode(air.stream().mapToLong(BlockPos::asLong).sorted().toArray())));
    }
}
