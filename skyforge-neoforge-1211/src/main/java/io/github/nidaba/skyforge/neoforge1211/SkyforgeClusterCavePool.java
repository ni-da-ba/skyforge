package io.github.nidaba.skyforge.neoforge1211;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Development cluster only. Flood one connected depression in an existing sealed pocket. */
final class SkyforgeClusterCavePool {
    static Set<BlockPos> fill(Set<BlockPos> pocket, Predicate<BlockPos> belowLake) {
        if (pocket.isEmpty() || pocket.stream().anyMatch(p -> !belowLake.test(p))) return Set.of();
        var bottom = pocket.stream().min(Comparator.comparingInt((BlockPos p) -> p.getY())
                .thenComparingLong(BlockPos::asLong)).orElseThrow();
        int top = pocket.stream().mapToInt(BlockPos::getY).max().orElseThrow();
        if (top - bottom.getY() < 2) return Set.of();
        int stage = bottom.getY() + (top - bottom.getY()) / 2;
        var submerged = new HashSet<>(pocket);
        submerged.removeIf(p -> p.getY() > stage);
        var wet = component(submerged, bottom);
        if (wet.stream().noneMatch(p -> p.getY() == stage && pocket.contains(p.above()))) return Set.of();
        return Set.copyOf(wet);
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
