package io.github.nidaba.skyforge.neoforge1211;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Conservative dry floor connectivity. Input must already have a verified full-block shell. */
record SkyforgeClusterCaveRoute(BlockPos start, BlockPos end, int span, int floorCells) {
    static final SkyforgeClusterCaveRoute EMPTY = new SkyforgeClusterCaveRoute(null, null, 0, 0);

    /** Shortest reversible cardinal walk between specific feet positions, including one-block jumps. */
    static int distance(Set<BlockPos> air, BlockPos start, BlockPos goal) {
        return distance(air, Set.of(), start, goal);
    }

    // Keep water in the cavity mask so it cannot act as a solid floor.
    static int distance(Set<BlockPos> air, Set<BlockPos> water, BlockPos start, BlockPos goal) {
        var feet = new HashSet<BlockPos>();
        for (var pos : air) {
            if (!air.contains(pos.below()) && air.contains(pos.above())
                    && !water.contains(pos) && !water.contains(pos.above())) feet.add(pos);
        }
        var clear = air;
        if (!water.isEmpty()) {
            clear = new HashSet<>(air);
            clear.removeAll(water);
        }
        if (!feet.remove(start)) return -1;
        var queue = new ArrayDeque<BlockPos>();
        queue.add(start);
        for (int steps = 0; !queue.isEmpty(); steps++) {
            for (int n = queue.size(); n > 0; n--) {
                var pos = queue.remove();
                if (goal.equals(pos)) return steps;
                expand(clear, feet, queue, pos);
            }
        }
        return -1;
    }

    static void expand(Set<BlockPos> air, Set<BlockPos> feet, ArrayDeque<BlockPos> queue, BlockPos p) {
        for (var d : Direction.Plane.HORIZONTAL) {
            var next = p.relative(d);
            if (feet.remove(next)) queue.add(next);
            // A reversible jump needs clearance above the lower landing.
            if (air.contains(p.above(2)) && feet.remove(next.above())) queue.add(next.above());
            if (air.contains(next.above()) && feet.remove(next.below())) queue.add(next.below());
        }
    }

    static SkyforgeClusterCaveRoute best(Set<BlockPos> air) {
        return best(air, Set.of());
    }

    static SkyforgeClusterCaveRoute best(Set<BlockPos> air, Set<BlockPos> obstacles) {
        var feet = new HashSet<BlockPos>();
        for (var p : air) {
            if (!air.contains(p.below()) && !obstacles.contains(p.below()) && air.contains(p.above())) feet.add(p);
        }
        var best = EMPTY;
        var queue = new ArrayDeque<BlockPos>();
        // Use the four signed horizontal projections to find the maximum Manhattan
        // separation within each connected floor, independent of traversal order.
        for (var seed : air) {
            if (!feet.remove(seed)) continue;
            queue.add(seed);
            BlockPos[] low = {seed, seed};
            BlockPos[] high = {seed, seed};
            int count = 0;
            while (!queue.isEmpty()) {
                var p = queue.remove();
                count++;
                for (int i = 0; i < 2; i++) {
                    if (compare(p, low[i], i) < 0) low[i] = p;
                    if (compare(p, high[i], i) > 0) high[i] = p;
                }
                expand(air, feet, queue, p);
            }
            for (int i = 0; i < 2; i++) {
                int span = project(high[i], i) - project(low[i], i);
                var route = new SkyforgeClusterCaveRoute(low[i], high[i], span, count);
                if (route.betterThan(best)) best = route;
            }
        }
        return best;
    }

    boolean betterThan(SkyforgeClusterCaveRoute other) {
        if (span != other.span) return span > other.span;
        if (floorCells != other.floorCells) return floorCells > other.floorCells;
        if (start == null) return false;
        return start.equals(other.start) ? end.asLong() < other.end.asLong() : start.asLong() < other.start.asLong();
    }

    private static int compare(BlockPos a, BlockPos b, int i) {
        int order = Integer.compare(project(a, i), project(b, i));
        return order == 0 ? Long.compare(a.asLong(), b.asLong()) : order;
    }

    private static int project(BlockPos p, int i) {
        return p.getX() + (i == 0 ? p.getZ() : -p.getZ());
    }
}
