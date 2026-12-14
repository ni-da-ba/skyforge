package io.github.nidaba.skyforge.neoforge1211;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Development cluster only. Flood connected depressions within the approved cave mask. */
final class SkyforgeClusterCavePool {
    static Set<BlockPos> fill(Set<BlockPos> pocket, Predicate<BlockPos> belowLake) {
        if (pocket.isEmpty() || pocket.stream().anyMatch(p -> !belowLake.test(p))) return Set.of();
        var bottom = pocket.stream().min(Comparator.comparingInt((BlockPos p) -> p.getY())
                .thenComparingLong(BlockPos::asLong)).orElseThrow();
        int top = pocket.stream().mapToInt(BlockPos::getY).max().orElseThrow();
        if (top - bottom.getY() < 2) return Set.of();
        int stage = bottom.getY() + (top - bottom.getY()) / 2;
        return flood(pocket, bottom, stage);
    }

    static Set<BlockPos> shallow(Set<BlockPos> passage) {
        if (passage.isEmpty()) return Set.of();
        var bottom = passage.stream().min(Comparator.comparingInt((BlockPos p) -> p.getY())
                .thenComparingLong(BlockPos::asLong)).orElseThrow();
        return flood(passage, bottom, bottom.getY() + 1);
    }

    private static Set<BlockPos> flood(Set<BlockPos> pocket, BlockPos bottom, int stage) {
        var submerged = new HashSet<>(pocket);
        submerged.removeIf(p -> p.getY() > stage);
        var wet = component(submerged, bottom);
        if (wet.stream().noneMatch(p -> p.getY() == stage && pocket.contains(p.above()))) return Set.of();
        return Set.copyOf(wet);
    }

    static Set<BlockPos> banks(Set<BlockPos> passage, Set<BlockPos> water) {
        var banks = new HashSet<BlockPos>();
        for (var p : water) {
            if (!passage.contains(p.above()) || !passage.contains(p.above(2))
                    || water.contains(p.above())) continue;
            for (var d : Direction.Plane.HORIZONTAL) {
                var feet = p.above().relative(d);
                if (!passage.contains(feet.below()) && passage.contains(feet)
                        && passage.contains(feet.above())) banks.add(feet);
            }
        }
        return banks;
    }

    static Set<BlockPos> component(Set<BlockPos> cave, BlockPos start) {
        if (!cave.contains(start)) return Set.of();
        var seen = new HashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        seen.add(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            var p = queue.remove();
            for (var d : Direction.values()) {
                var next = p.relative(d);
                if (cave.contains(next) && seen.add(next)) queue.add(next);
            }
        }
        return seen;
    }
}
