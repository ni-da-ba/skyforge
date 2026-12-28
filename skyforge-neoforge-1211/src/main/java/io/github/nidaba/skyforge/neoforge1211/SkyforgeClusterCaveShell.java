package io.github.nidaba.skyforge.neoforge1211;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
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
    record Plan(Set<BlockPos> dry, Set<BlockPos> air, Set<Long> origins, Map<Long, int[]> votes,
            BlockPos[] order, int wetCount) {}

    static Plan plan(Set<BlockPos> passage, Set<BlockPos> head, Set<BlockPos> water,
            Set<BlockPos> wet, Map<Long, SkyforgeClusterBiomeField.Habitat> inputs) {
        var air = new HashSet<>(passage);
        air.addAll(head);
        var origins = new java.util.TreeSet<Long>();
        for (var p : air) origins.add(net.minecraft.world.level.ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4));
        var order = new BlockPos[wet.size() + passage.size()];
        int i = 0;
        for (var p : wet) order[i++] = p;
        for (var p : passage) order[i++] = p;
        return new Plan(new HashSet<>(passage), air, origins, SkyforgeClusterBiomeField.votes(air, water, inputs),
                order, wet.size());
    }

    static java.util.concurrent.CompletableFuture<Plan> prepare(
            SkyforgeClusterCaveShell dry, SkyforgeClusterCaveShell wet, Set<BlockPos> head,
            Set<BlockPos> water, Map<Long, SkyforgeClusterBiomeField.Habitat> inputs) {
        return java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            while (!dry.advance(4096)) { }
            while (!wet.advance(4096)) { }
            return plan(dry.passage, head, water, wet.passage, inputs);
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
