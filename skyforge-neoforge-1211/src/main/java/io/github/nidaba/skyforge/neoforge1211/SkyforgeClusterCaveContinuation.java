package io.github.nidaba.skyforge.neoforge1211;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;

/** Follow the original provider floor past the first patch without inventing a connector. */
final class SkyforgeClusterCaveContinuation {
    private static Set<BlockPos> floors(Set<BlockPos> air) {
        var feet = new HashSet<BlockPos>();
        for (var p : air) {
            if (!air.contains(p.below()) && air.contains(p.above())) feet.add(p);
        }
        return feet;
    }

    static Set<BlockPos> grow(Set<BlockPos> first, BlockPos start, Set<BlockPos> source, int budget) {
        var feet = floors(source);
        if (!source.containsAll(first) || !feet.remove(start)) return Set.of();
        var queue = new ArrayDeque<BlockPos>();
        var extra = new LinkedHashSet<BlockPos>();
        queue.add(start);
        while (!queue.isEmpty()) {
            var p = queue.remove();
            if (!first.contains(p)) {
                int height = 2;
                while (source.contains(p.above(height))) height++;
                if (extra.size() + height > budget) continue;
                for (int i = 0; i < height; i++) extra.add(p.above(i));
            }
            SkyforgeClusterCaveRoute.expand(source, feet, queue, p);
        }
        return extra;
    }

    // Measure distance from every original floor, so widening a room by one block
    // cannot masquerade as a second passage. Reject disconnected additions.
    record Reach(BlockPos end, int depth, int floors) {}

    static Reach measure(Set<BlockPos> first, Set<BlockPos> extra, BlockPos start) {
        var all = new HashSet<>(first);
        all.addAll(extra);
        var feet = floors(all);
        var queue = new ArrayDeque<BlockPos>();
        if (!feet.remove(start)) return null;
        queue.add(start);
        var original = new ArrayDeque<BlockPos>();
        var initial = floors(first);
        initial.remove(start);
        while (!queue.isEmpty()) {
            var p = queue.remove();
            original.add(p);
            feet.remove(p);
            SkyforgeClusterCaveRoute.expand(first, initial, queue, p);
        }
        var expected = floors(extra);
        int count = expected.size();
        Reach far = null;
        for (int depth = 0; !original.isEmpty(); depth++) {
            for (int i = original.size(); i > 0; i--) {
                var p = original.remove();
                if (expected.remove(p)) far = new Reach(p, depth, count);
                SkyforgeClusterCaveRoute.expand(all, feet, original, p);
            }
        }
        return expected.isEmpty() ? far : null;
    }
}
