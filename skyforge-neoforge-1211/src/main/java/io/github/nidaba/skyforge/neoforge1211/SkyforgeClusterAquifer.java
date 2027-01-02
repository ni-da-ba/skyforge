package io.github.nidaba.skyforge.neoforge1211;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;

/** Keep provider water together with its overlying cave air. The dry run
 * collector deliberately excludes such columns because their floor is fluid. */
final class SkyforgeClusterAquifer {
    final Set<BlockPos> water = new LinkedHashSet<>();
    final Set<BlockPos> head = new HashSet<>();

    void collect(SkyforgeClusterProviderCaveSurvey.Sample sample, ChunkPos destination, int i, int shift,
            Predicate<BlockPos> safe) {
        for (int k = i; k < sample.waterSources.length(); k += 256) {
            if (!sample.waterSources.get(k)) continue;
            int first = k;
            while (sample.waterSources.get(k + 256)) k += 256;
            int surface = k;
            while (sample.dry.get(k + 256)) k += 256;
            if (first < 256 || !sample.rock.get(first - 256) || !sample.rock.get(k + 256)) continue;
            var base = new BlockPos(destination.getMinBlockX() + (i & 15),
                    sample.bottom + (first >> 8) + shift, destination.getMinBlockZ() + (i >> 4));
            int height = 1 + ((k - first) >> 8);
            int n = 0;
            while (n < height && safe.test(base.above(n))) n++;
            if (n == height) for (int y = 0; y < height; y++)
                (first + y * 256 <= surface ? water : head).add(base.above(y));
        }
    }

    static boolean drains(BlockPos p, Set<BlockPos> air) {
        if (air.contains(p.below())) return true;
        for (var d : Direction.Plane.HORIZONTAL) if (air.contains(p.relative(d))) return true;
        return false;
    }

    // Once collection ends the water candidates are read-only until join.
    // Component membership is independent of dry passages and their entrances.
    record Components(java.util.List<Set<BlockPos>> pools, long nanos) {}

    // Components depend only on the pre-seal water. Preserve the traversal order too,
    // since small pools retain iteration order through placement.
    static final class SurveyPlan {
        private final java.util.List<BlockPos> candidates;
        private final Components components;

        SurveyPlan(SkyforgeClusterAquifer forecast) {
            candidates = java.util.List.copyOf(forecast.water);
            components = forecast.components();
        }

        boolean matches(Set<BlockPos> live) {
            if (live.size() != candidates.size()) return false;
            int i = 0;
            for (var p : live) if (!p.equals(candidates.get(i++))) return false;
            return true;
        }

        Components resolve(SkyforgeClusterAquifer live) {
            return matches(live.water) ? components : live.components();
        }

        boolean reused(Components result) { return result == components; }

        void sealForecast(SkyforgeClusterAquifer forecast, Set<BlockPos> dry) {
            forecast.seal(dry, components);
        }
    }

    Components components() {
        long start = System.nanoTime();
        var todo = new LinkedHashSet<>(water);
        var pools = new java.util.ArrayList<Set<BlockPos>>();
        while (!todo.isEmpty()) {
            var pool = SkyforgeClusterProviderPassage.take(todo, Integer.MAX_VALUE);
            if (pool.size() >= 32) pools.add(pool);
        }
        return new Components(pools, System.nanoTime() - start);
    }

    java.util.concurrent.CompletableFuture<Components> survey() {
        return survey(null);
    }

    java.util.concurrent.CompletableFuture<Components> survey(SurveyPlan plan) {
        return java.util.concurrent.CompletableFuture.supplyAsync(
                () -> plan == null ? components() : plan.resolve(this),
                task -> Thread.ofVirtual().name("skyforge-aquifer-components").start(task));
    }

    void seal(Set<BlockPos> dry) {
        seal(dry, components());
    }

    void seal(Set<BlockPos> dry, Components components) {
        head.removeAll(dry);
        water.clear();
        var retained = new HashSet<BlockPos>();
        for (var pool : components.pools()) {
            if (pool.stream().anyMatch(p -> drains(p, dry) || drains(p, head))) continue;
            if (pool.stream().filter(p -> head.contains(p.above()) || dry.contains(p.above())).count() < 8) continue;
            water.addAll(pool);
            for (var p : pool) for (var q = p.above(); head.contains(q); q = q.above()) retained.add(q);
        }
        head.retainAll(retained);
    }
}
