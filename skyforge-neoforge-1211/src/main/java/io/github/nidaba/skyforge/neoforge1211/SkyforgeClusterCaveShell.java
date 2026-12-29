package io.github.nidaba.skyforge.neoforge1211;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;

/** Multi-source Manhattan expansion. The selected passage stays fixed during planning.
 * No block state or clearance result is cached. */
final class SkyforgeClusterCaveShell {
    private static final Direction[] SIDES = Direction.values();
    private final Set<BlockPos> passage;
    private final Iterator<BlockPos> seeds;
    private final Set<BlockPos> shell = new HashSet<>();
    private final Map<Long, java.util.List<BlockPos>> batches = new java.util.HashMap<>();
    private final java.util.List<BlockPos> faces = new java.util.ArrayList<>();
    private final ArrayDeque<BlockPos> frontier = new ArrayDeque<>();
    private int depth;
    private int left;

    SkyforgeClusterCaveShell(Set<BlockPos> passage) {
        this.passage = passage;
        seeds = passage.iterator();
    }

    // Transfer section masks once. Two vertically stacked passages can share
    // a section, so publishing a later member must preserve earlier bits.
    static final class Protection {
        private final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<java.util.BitSet> sections =
                new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();

        Protection(Set<BlockPos> dry) {
            for (var p : dry) {
                long key = SectionPos.asLong(p);
                var bits = sections.get(key);
                if (bits == null) {
                    bits = new java.util.BitSet(4096);
                    sections.put(key, bits);
                }
                bits.set(SectionPos.sectionRelativePos(p));
            }
        }

        void absorb(Protection incoming) {
            for (var entry : incoming.sections.long2ObjectEntrySet()) {
                var prior = sections.putIfAbsent(entry.getLongKey(), entry.getValue());
                if (prior != null) prior.or(entry.getValue());
            }
        }

        boolean contains(BlockPos p) {
            var bits = sections.get(SectionPos.asLong(p));
            return bits != null && bits.get(SectionPos.sectionRelativePos(p));
        }
    }

    // Transfer exclusive access to both plans until join. No world, chunk or
    // search reference escapes, even if the world closes before completion.
    record Plan(Set<BlockPos> dry, Set<BlockPos> air, Set<Long> origins, Map<Long, int[]> votes,
            BlockPos[] order, int wetCount, Map<Long, java.util.List<BlockPos>> preCarved, Protection protection) {}

    static Plan plan(Set<BlockPos> passage, Set<BlockPos> head, Set<BlockPos> water,
            Set<BlockPos> wet, Set<BlockPos> early, Map<Long, SkyforgeClusterBiomeField.Habitat> inputs) {
        // Group the live air check by chunk. Omit only these cells from the
        // rollback journal, never from the shell, habitat or saved passage.
        var batches = new java.util.HashMap<Long, java.util.List<BlockPos>>();
        for (var p : early) {
            if (!passage.contains(p) || wet.contains(p))
                throw new IllegalStateException("Early cave disagrees with full selection at " + p);
            long key = net.minecraft.world.level.ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4);
            batches.computeIfAbsent(key, ignored -> new java.util.ArrayList<>()).add(p);
        }
        var air = new HashSet<>(passage);
        air.addAll(head);
        var origins = new java.util.TreeSet<Long>();
        for (var p : air) origins.add(net.minecraft.world.level.ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4));
        var order = new BlockPos[wet.size() + passage.size() - early.size()];
        int i = 0;
        for (var p : wet) order[i++] = p;
        for (var p : passage) if (!early.contains(p)) order[i++] = p;
        return new Plan(new HashSet<>(passage), air, origins, SkyforgeClusterBiomeField.votes(air, water, inputs),
                order, wet.size(), batches, new Protection(passage));
    }

    static java.util.concurrent.CompletableFuture<Plan> prepare(
            SkyforgeClusterCaveShell dry, SkyforgeClusterCaveShell wet, Set<BlockPos> head,
            Set<BlockPos> water, Set<BlockPos> early, Map<Long, SkyforgeClusterBiomeField.Habitat> inputs) {
        return java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            while (!dry.advance(4096)) { }
            while (!wet.advance(4096)) { }
            return plan(dry.passage, head, water, wet.passage, early, inputs);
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
                if (!passage.contains(q) && shell.add(q)) {
                    long key = net.minecraft.world.level.ChunkPos.asLong(q.getX() >> 4, q.getZ() >> 4);
                    batches.computeIfAbsent(key, ignored -> new java.util.ArrayList<>()).add(q);
                    if (depth == 0) faces.add(q);
                    if (depth + 1 < SkyforgeClusterCave.SHELL) frontier.addLast(q);
                }
            }
        }
        return false;
    }

    Set<BlockPos> positions() { return shell; }
    Map<Long, java.util.List<BlockPos>> batches() { return batches; }
    java.util.List<BlockPos> faces() { return faces; }
}
