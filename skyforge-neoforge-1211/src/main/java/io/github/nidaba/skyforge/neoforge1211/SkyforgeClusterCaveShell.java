package io.github.nidaba.skyforge.neoforge1211;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Multi-source Manhattan expansion. The selected passage stays fixed during planning.
 * Only geometry survives a yield. No block state or clearance result is cached. */
final class SkyforgeClusterCaveShell {
    private static final Direction[] SIDES = Direction.values();
    private final Set<BlockPos> passage;
    private final Iterator<BlockPos> seeds;
    private final Set<BlockPos> shell = new HashSet<>();
    private final ArrayDeque<BlockPos> frontier = new ArrayDeque<>();
    private int depth;
    private int left;

    SkyforgeClusterCaveShell(Set<BlockPos> passage) {
        this.passage = passage;
        seeds = passage.iterator();
    }

    boolean advance(int budget) {
        if (budget <= 0) throw new IllegalArgumentException("Expected positive shell budget");
        while (budget-- > 0) {
            BlockPos p;
            if (seeds.hasNext()) {
                p = seeds.next();
            } else {
                if (left == 0) {
                    if (depth >= SkyforgeClusterCave.SHELL - 1 || frontier.isEmpty()) return true;
                    depth++;
                    left = frontier.size();
                }
                p = frontier.removeFirst();
                left--;
            }
            for (var side : SIDES) {
                var q = p.relative(side);
                if (!passage.contains(q) && shell.add(q) && depth + 1 < SkyforgeClusterCave.SHELL)
                    frontier.addLast(q);
            }
        }
        return false;
    }

    Set<BlockPos> positions() { return shell; }
}
