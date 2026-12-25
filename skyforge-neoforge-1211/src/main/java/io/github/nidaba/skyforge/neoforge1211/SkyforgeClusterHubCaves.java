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
    private static final int EXTENSION_LIMIT = 8192;
    private static final int MAX_SYSTEMS = 4;
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private final Map<String, Search> searches = new HashMap<>();
    private final Map<String, Set<BlockPos>> passages = new HashMap<>();
    private final Map<String, Set<BlockPos>> openings = new HashMap<>();
    private final Set<BlockPos> protectedCells = new HashSet<>();

    boolean protects(BlockPos p) { return protectedCells.contains(p); }

    private void remember(String label, Set<BlockPos> air, Set<BlockPos> exterior) {
        passages.put(label, Set.copyOf(air));
        openings.put(label, Set.copyOf(exterior));
        for (var p : exterior) {
            protectedCells.add(p);
            protectedCells.add(p.below());
        }
        if (!exterior.isEmpty()) protectedCells.addAll(air);
    }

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
        if (!search.best.isEmpty() && search.commit(level, lake, label)) {
            remember(label, search.best, search.exterior);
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
        private final Set<BlockPos> exterior = new HashSet<>();
        private final Set<BlockPos> approach = new LinkedHashSet<>();
        private int column;
        private int waits;
        private int sampledMinerals;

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

        // Permit air only above a real, dry, supported top. Never use a side
        // void, an interior gap or a missing neighbour as daylight.
        private boolean daylight(ServerLevel level, SkyforgeClusterLake lake, BlockPos p) {
            var pos = new ChunkPos(p);
            if (!footprint.contains(pos.toLong()) || lake.contains(p)) return false;
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(pos).orElse(null);
            if (ground == null) return false;
            int y = ground.firstFree(volume.id(), p.getX(), p.getZ(), level.getMinBuildHeight(),
                    level.getHeight()).orElse(Integer.MAX_VALUE);
            if (y > p.getY() || y < p.getY() - 12 || !level.getBlockState(p).isAir()) return false;
            var floor = new BlockPos(p.getX(), y - 1, p.getZ());
            return solid(level, lake, floor) && solid(level, lake, floor.below(3))
                    && level.getBlockState(floor.above()).isAir();
        }

        private boolean terrain(ServerLevel level, SkyforgeClusterLake lake, BlockPos p) {
            if (!solid(level, lake, p)) return false;
            var state = level.getBlockState(p);
            return state.is(Blocks.STONE) || state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK)
                    || state.is(Blocks.COARSE_DIRT) || state.is(Blocks.ANDESITE);
        }

        private void extend(ServerLevel level, SkyforgeClusterLake lake) {
            if (best.isEmpty()) return;
            approach.removeAll(best);
            var fringe = new LinkedHashSet<BlockPos>();
            var queue = new java.util.ArrayDeque<BlockPos>();
            for (var p : best) for (var d : net.minecraft.core.Direction.values()) {
                var q = p.relative(d);
                if (approach.remove(q)) queue.add(q);
            }
            while (!queue.isEmpty()) {
                var p = queue.remove();
                fringe.add(p);
                for (var d : net.minecraft.core.Direction.values()) {
                    var q = p.relative(d);
                    if (approach.remove(q)) queue.add(q);
                }
            }
            if (fringe.isEmpty() || fringe.size() > EXTENSION_LIMIT) return;
            var combined = new LinkedHashSet<>(best);
            combined.addAll(fringe);
            var exposed = new HashSet<BlockPos>();
            for (var p : fringe) {
                if (!combined.contains(p.above()) && daylight(level, lake, p.above())) {
                    var foot = p;
                    while (combined.contains(foot.below())) foot = foot.below();
                    if (foot.getY() < p.getY()) exposed.add(foot);
                }
            }
            var route = SkyforgeClusterDaylight.find(combined, exposed);
            if (route == null) return;
            best = combined;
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
            var edge = new HashMap<BlockPos, Boolean>();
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
                    if ((column & 255) == 0 && ground.caveSample.geology != null)
                        sampledMinerals += ground.caveSample.geology.mineralSamples;
                    int until = column + 16;
                    for (; column < until; column++) {
                        int i = column & 255;
                        int x = pos.getMinBlockX() + (i & 15), z = pos.getMinBlockZ() + (i >> 4);
                        int free = ground.firstFree(volume.id(), x, z, level.getMinBuildHeight(),
                                level.getHeight()).orElse(Integer.MIN_VALUE);
                        if (free != Integer.MIN_VALUE && (Math.abs(x) > 12 || Math.abs(z) > 12)) {
                            SkyforgeClusterProviderPassage.collect(ground.caveSample, pos, i, water - ground.sourceWater,
                                    p -> p.getY() >= free - 20 && p.getY() < free + 12
                                            && (p.getY() >= free || (terrain(level, lake, p)
                                            && SkyforgeClusterCave.buffered(p, q -> edge.computeIfAbsent(q,
                                            k -> solid(level, lake, k) || daylight(level, lake, k))))), approach);
                            for (int y = free; y < free + 12; y++) approach.remove(new BlockPos(x, y, z));
                        }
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
                    extend(level, lake);
                    return true;
                }
            } while (System.nanoTime() - started < 3_000_000L);
            return false;
        }

        boolean commit(ServerLevel level, SkyforgeClusterLake lake, String label) {
            var checked = new HashMap<BlockPos, Boolean>();
            for (var p : best) {
                if (!SkyforgeClusterCave.buffered(p, q -> checked.computeIfAbsent(q, key -> {
                    if (solid(level, lake, key)) return true;
                    if (!daylight(level, lake, key)) return false;
                    exterior.add(key);
                    return true;
                })) || !terrain(level, lake, p)
                        || SkyforgeNeoForge1211SurfaceStage.isSolidOwnedByOtherVolume(
                                volume.id(), p.getX(), p.getY(), p.getZ()).orElse(true)) return false;
            }
            var written = new HashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
            try {
                // Reuse the already validated three-block shell. Only exchange buried host
                // rock, keeping the surface mantle, exposed island skin and beds untouched.
                int changes = 0, matches = 0, minerals = 0;
                for (var p : checked.keySet()) {
                    if (best.contains(p) || exterior.contains(p)) continue;
                    var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(p)).orElseThrow();
                    var target = SkyforgeClusterGeology.source(ground, p, water);
                    if (target == null) continue;
                    var original = level.getBlockState(p);
                    if (!original.is(Blocks.STONE) && !original.is(Blocks.DEEPSLATE)) continue;
                    int top = ground.firstFree(volume.id(), p.getX(), p.getZ(),
                            level.getMinBuildHeight(), level.getHeight()).orElse(Integer.MIN_VALUE);
                    if (top <= p.getY() + MinecraftNativeSurfaceSnapshot.SURFACE_STRATA_DEPTH) continue;
                    if (original.is(target)) { matches++; continue; }
                    boolean buried = true;
                    for (var d : net.minecraft.core.Direction.values()) {
                        if (!solid(level, lake, p.relative(d))) { buried = false; break; }
                    }
                    if (!buried || SkyforgeNeoForge1211SurfaceStage.isSolidOwnedByOtherVolume(
                            volume.id(), p.getX(), p.getY(), p.getZ()).orElse(true)) continue;
                    written.put(p, original);
                    if (!level.setBlock(p, target.defaultBlockState(), FLAGS))
                        throw new IllegalStateException("Native geology write failed at " + p);
                    if (level.getBlockState(p).getBlock() != target)
                        throw new IllegalStateException("Native geology mismatch at " + p);
                    changes++;
                    if (SkyforgeClusterGeology.mineral(target)) minerals++;
                }
                if (SkyforgeAutomatedAcceptanceHarness.serverMode())
                    SkyforgeAutomatedAcceptanceHarness.record(Map.of(label + "SourceChanges", changes,
                            label + "SourceMatches", matches, label + "SourceMinerals", minerals,
                            label + "SampledMinerals", sampledMinerals));
                for (var p : best) {
                    written.put(p, level.getBlockState(p));
                    if (!level.setBlock(p, Blocks.CAVE_AIR.defaultBlockState(), FLAGS))
                        throw new IllegalStateException("Failed native passage write at " + p);
                }
                return true;
            } catch (RuntimeException failure) {
                written.forEach((p, state) -> level.setBlock(p, state, FLAGS));
                throw failure;
            }
        }
    }

    void save(CompoundTag tag) {
        openings.forEach((label, sky) -> tag.putLongArray(label + "Daylight",
                sky.stream().mapToLong(BlockPos::asLong).sorted().toArray()));
        passages.forEach((label, air) -> tag.putLongArray(label + "NativePassage",
                air.stream().mapToLong(BlockPos::asLong).sorted().toArray()));
    }

    void restore(CompoundTag tag, String label, SkyIslandWorldVolume volume, Set<Long> water) {
        long[] keys = tag.getLongArray(label + "NativePassage");
        if (keys.length == 0) return;
        if (!SkyforgeClusterSummits.hub() || keys.length > MEMBER_LIMIT + EXTENSION_LIMIT)
            throw new IllegalStateException("Invalid native passage size");
        var air = new HashSet<BlockPos>();
        for (long key : keys) {
            var p = BlockPos.of(key);
            if (!volume.bounds().contains(p.getX(), p.getY(), p.getZ()) || water.contains(key) || !air.add(p))
                throw new IllegalStateException("Invalid native passage cell " + p);
        }
        systems(air);
        var sky = new HashSet<BlockPos>();
        for (long key : tag.getLongArray(label + "Daylight")) {
            var p = BlockPos.of(key);
            if (water.contains(key) || air.contains(p) || !sky.add(p)
                    || SkyforgeClusterCave.buffered(p, q -> !air.contains(q)))
                throw new IllegalStateException("Invalid daylight cell " + p);
        }
        remember(label, air, sky);
    }

    static int systems(Set<BlockPos> air) {
        var remaining = new LinkedHashSet<>(air);
        int count = 0;
        while (!remaining.isEmpty()) {
            var patch = SkyforgeClusterProviderPassage.take(remaining, MEMBER_LIMIT + EXTENSION_LIMIT);
            var route = SkyforgeClusterCaveRoute.best(patch);
            if (++count > MAX_SYSTEMS || route.span() < 12 || route.floorCells() < 24)
                throw new IllegalStateException("Invalid native passage network");
        }
        return count;
    }

    void verify(ServerLevel level, SkyforgeClusterLake lake, String label) {
        var air = passages.getOrDefault(label, Set.of());
        var sky = openings.getOrDefault(label, Set.of());
        if (air.isEmpty()) return;
        for (var p : air) {
            if (!SkyforgeClusterCave.buffered(p, q -> {
                var chunk = level.getChunkSource().getChunkNow(q.getX() >> 4, q.getZ() >> 4);
                if (chunk == null || lake.contains(q)) return false;
                var state = chunk.getBlockState(q);
                return air.contains(q) || sky.contains(q) ? state.isAir()
                        : state.getFluidState().isEmpty() && state.isCollisionShapeFullBlock(chunk, q);
            })) throw new IllegalStateException("Lost native passage shell at " + p);
        }
        SkyforgeClusterGeology.verify(level, label, air);
        var route = SkyforgeClusterCaveRoute.best(air);
        if (route.span() < 12 || route.floorCells() < 24) throw new IllegalStateException("Lost native floor route");
        String prefix = label + "Passage";
        var exposed = new HashSet<BlockPos>();
        for (var p : air) if (sky.contains(p.above())) {
            var foot = p;
            while (air.contains(foot.below())) foot = foot.below();
            if (foot.getY() < p.getY()) exposed.add(foot);
        }
        var entry = SkyforgeClusterDaylight.find(air, exposed);
        if (entry != null) SkyforgeAutomatedAcceptanceHarness.record(Map.of(
                prefix + "Mouth", entry.mouth().toShortString(),
                prefix + "Inside", entry.inside().toShortString(), prefix + "EntryWalk", entry.steps()));
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(prefix + "Cells", air.size(),
                prefix + "Systems", systems(air),
                prefix + "Walk", SkyforgeClusterCaveRoute.distance(air, route.start(), route.end()),
                prefix + "Start", route.start().toShortString(), prefix + "End", route.end().toShortString(),
                prefix + "Span", route.span(), prefix + "Floors", route.floorCells(),
                prefix + "Hash", java.util.Arrays.hashCode(air.stream().mapToLong(BlockPos::asLong).sorted().toArray())));
    }
}
