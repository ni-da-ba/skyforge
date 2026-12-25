package io.github.nidaba.skyforge.neoforge1211;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;

/** A provider floor reaching daylight and a reversible walk into covered terrain. */
record SkyforgeClusterDaylight(BlockPos mouth, BlockPos inside, int steps) {
    static SkyforgeClusterDaylight find(Set<BlockPos> air, Set<BlockPos> exposed) {
        if (exposed.isEmpty()) return null;
        var feet = new HashSet<BlockPos>();
        for (var p : air)
            if (!air.contains(p.below()) && air.contains(p.above())) feet.add(p);
        var queue = new ArrayDeque<BlockPos>();
        var origins = new HashMap<BlockPos, BlockPos>();
        exposed.stream().filter(feet::remove).sorted(Comparator.comparingLong(BlockPos::asLong)).forEach(p -> {
            queue.add(p);
            origins.put(p, p);
        });
        SkyforgeClusterDaylight result = null;
        var next = new ArrayDeque<BlockPos>();
        for (int steps = 0; !queue.isEmpty(); steps++) {
            for (int n = queue.size(); n > 0; n--) {
                var p = queue.remove();
                if (steps >= 12 && (result == null || result.steps < steps))
                    result = new SkyforgeClusterDaylight(origins.get(p), p, steps);
                SkyforgeClusterCaveRoute.expand(air, feet, next, p);
                while (!next.isEmpty()) {
                    var q = next.remove();
                    origins.put(q, origins.get(p));
                    queue.add(q);
                }
            }
        }
        return result;
    }
}
