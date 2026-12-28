package io.github.nidaba.skyforge.neoforge1211;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Multi-source Manhattan expansion. The selected passage stays fixed during planning.
 * No block state or clearance result is cached. */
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

    // Transfer exclusive access to both plans until join. No world, chunk or
    // search reference escapes, even if the world closes before completion.
    static java.util.concurrent.CompletableFuture<Void> prepare(
            SkyforgeClusterCaveShell dry, SkyforgeClusterCaveShell wet) {
        return java.util.concurrent.CompletableFuture.runAsync(() -> {
            while (!dry.advance(4096)) { }
            while (!wet.advance(4096)) { }
        }, task -> Thread.ofVirtual().name("skyforge-cave-shell").start(task));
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
