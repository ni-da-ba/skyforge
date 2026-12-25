package io.github.nidaba.skyforge.neoforge1211;

import io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;

/** Fresh Basin fixture only. Each vertical air run travels intact or is rejected. */
final class SkyforgeClusterProviderPassage {
    record Option(Set<BlockPos> air, SkyforgeClusterCaveRoute route, int shift) {}
    private final SkyforgeClusterProviderCaveSurvey.Window window;
    private final Set<BlockPos> pocket;
    private final Set<BlockPos> eligible = new LinkedHashSet<>();
    private final HashMap<Integer, Set<BlockPos>> windows = new HashMap<>();
    private final HashMap<BlockPos, Boolean> checked = new HashMap<>();
    private final ArrayList<Option> options = new ArrayList<>();
    private int offset = 16;
    private int column;

    SkyforgeClusterProviderPassage(SkyforgeClusterProviderCaveSurvey.Window window, Set<BlockPos> pocket) {
        this.window = window;
        this.pocket = pocket;
    }

    boolean advance(ServerLevel level, SkyIslandWorldVolumeId owner, SkyforgeClusterLake lake) {
        if (window == null || offset < -16) return true;
        int shift = window.shift() + offset;
        Predicate<BlockPos> solid = p -> checked.computeIfAbsent(p, q -> {
            if (pocket.contains(q) || lake.contains(q)) return false;
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(q)).orElseThrow();
            if (!ground.owns(owner, q)) return false;
            var state = level.getBlockState(q);
            return state.getFluidState().isEmpty() && state.isCollisionShapeFullBlock(level, q);
        });
        long start = System.nanoTime();
        if (column < 4096) {
            for (int i = 0; i < 256 && column < 4096; i++, column++) {
                if (i > 0 && System.nanoTime() - start >= 4_000_000L) break;
                var sample = window.samples()[column >> 8];
                int index = column & 255;
                int x = sample.pos.getMinBlockX() + (index & 15);
                int z = sample.pos.getMinBlockZ() + (index >> 4);
                if (x <= 352 || x >= 415 || z <= -64 || z >= -1) continue;
                collect(sample, index, shift, p -> p.getY() <= SkyforgeClusterCave.MAX_Y
                        && level.getBlockState(p).is(Blocks.STONE)
                        && !(level.getBlockState(p.above()).getBlock() instanceof FallingBlock)
                        && SkyforgeClusterCave.buffered(p, solid), eligible);
            }
            return false;
        }
        if (!eligible.isEmpty()) {
            windows.computeIfAbsent(shift, ignored -> Set.copyOf(eligible));
            var patch = take(eligible);
            var route = SkyforgeClusterCaveRoute.best(patch);
            if (route.span() >= 12 && route.floorCells() >= 24) options.add(new Option(patch, route, shift));
            return false;
        }
        column = 0;
        offset -= 16;
        checked.clear();
        return false;
    }

    Option best() {
        return options.stream().max(Comparator.comparingInt((Option o) -> o.route.span())
                .thenComparingInt(o -> o.route.floorCells())).orElse(null);
    }

    Set<BlockPos> continuation(Option option) {
        return SkyforgeClusterCaveContinuation.grow(option.air(), option.route().start(),
                windows.get(option.shift()), SkyforgeClusterCave.MAX_COMPONENT);
    }

    static void collect(SkyforgeClusterProviderCaveSurvey.Sample sample, int i, int shift,
            Predicate<BlockPos> allowed, Set<BlockPos> out) {
        collect(sample, sample.pos, i, shift, allowed, out);
    }

    static void collect(SkyforgeClusterProviderCaveSurvey.Sample sample, ChunkPos destination, int i, int shift,
            Predicate<BlockPos> allowed, Set<BlockPos> out) {
        collectRuns(sample, destination, i, shift, allowed, out, false);
    }

    static void collectVolume(SkyforgeClusterProviderCaveSurvey.Sample sample, ChunkPos destination, int i, int shift,
            Predicate<BlockPos> allowed, Set<BlockPos> out) {
        collectRuns(sample, destination, i, shift, allowed, out, true);
    }

    private static void collectRuns(SkyforgeClusterProviderCaveSurvey.Sample sample, ChunkPos destination, int i,
            int shift, Predicate<BlockPos> allowed, Set<BlockPos> out, boolean narrow) {
        for (int k = i; k < sample.dry.length(); k += 256) {
            if (!sample.dry.get(k)) continue;
            int first = k;
            while (sample.dry.get(k + 256)) k += 256;
            if ((!narrow && first == k) || first < 256 || !sample.rock.get(first - 256)
                    || !sample.rock.get(k + 256)) continue;
            var base = new BlockPos(destination.getMinBlockX() + (i & 15), sample.bottom + (first >> 8) + shift,
                    destination.getMinBlockZ() + (i >> 4));
            int height = 1 + ((k - first) >> 8);
            int n = 0;
            while (n < height && allowed.test(base.above(n))) n++;
            if (n == height) for (int y = 0; y < height; y++) out.add(base.above(y));
        }
    }

    // Expand laterally through touching runs. A large cavern can supply multiple bounded patches.
    static Set<BlockPos> take(Set<BlockPos> remaining) {
        return take(remaining, SkyforgeClusterCave.MAX_COMPONENT);
    }

    static Set<BlockPos> take(Set<BlockPos> remaining, int limit) {
        var patch = new LinkedHashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        queue.add(remaining.iterator().next());
        while (!queue.isEmpty()) {
            var p = queue.remove();
            if (!remaining.contains(p)) continue;
            while (remaining.contains(p.below())) p = p.below();
            int height = 1;
            while (remaining.contains(p.above(height))) height++;
            if (patch.size() + height > limit) {
                if (patch.isEmpty()) for (int y = 0; y < height; y++) remaining.remove(p.above(y));
                break;
            }
            for (int y = 0; y < height; y++) {
                var cell = p.above(y);
                remaining.remove(cell);
                patch.add(cell);
                for (var d : Direction.Plane.HORIZONTAL) {
                    var next = cell.relative(d);
                    if (remaining.contains(next)) queue.add(next);
                }
            }
        }
        return patch;
    }
}
