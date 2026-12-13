package io.github.nidaba.skyforge.neoforge1211;

import io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

/** One bounded, dry native component in fresh Basin review worlds. No entrances or aquifers. */
final class SkyforgeClusterCave {
    private static final int WIDTH = 4;
    private static final int SHELL = 3;
    private final Set<BlockPos> proposals = new LinkedHashSet<>();
    private Set<BlockPos> cells = Set.of();
    private int index;
    private SkyforgeNativeCarverCursor cursor;
    private boolean finished;

    long[] saved() {
        return cells.stream().mapToLong(BlockPos::asLong).sorted().toArray();
    }

    void restore(long[] saved) {
        // Never retrofit an older lake save, even if there is no cave marker.
        var restored = new HashSet<BlockPos>();
        for (long key : saved) restored.add(BlockPos.of(key));
        cells = Set.copyOf(restored);
        finished = true;
    }

    boolean advance(ServerLevel level, SkyforgeClusterLake lake, SkyIslandWorldVolumeId owner,
            SkyforgeExactVolumeBiomeResolver resolver) {
        if (finished) return true;
        // Only survey already loaded, freshly written chunks. Keep the margin for shell checks.
        for (int x = 21; x <= 26; x++) {
            for (int z = -5; z <= 0; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
                if (SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(x, z)).isEmpty()) {
                    if (SkyforgeAutomatedAcceptanceHarness.serverMode()) {
                        throw new IllegalStateException("Missing fresh Basin ground " + x + "," + z);
                    }
                    finished = true;
                    return true;
                }
            }
        }
        if (index < WIDTH * WIDTH) {
            var chunk = level.getChunkSource().getChunkNow(22 + index % WIDTH, -4 + index / WIDTH);
            if (cursor == null) {
                var generator = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
                cursor = new SkyforgeNativeCarverCursor(level, generator, resolver, owner, chunk,
                        chunk.getPos().getMiddleBlockPosition(222), 202, 244);
                cursor.captureAirOnly(proposals);
            }
            cursor.advance(chunk, 192);
            if (cursor.complete()) {
                var result = cursor.result();
                if (result.changedBlocks() != 0 || result.configuredCarvers() == 0) {
                    throw new IllegalStateException("Invalid native cave survey " + result);
                }
                cursor = null;
                index++;
            }
            return false;
        }

        // Check the real written shell outside the virtual carver read scope.
        var checked = new java.util.HashMap<BlockPos, Boolean>();
        Predicate<BlockPos> solid = p -> checked.computeIfAbsent(p, q -> {
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(q)).orElseThrow();
            if (!ground.owns(owner, q) || lake.contains(q)) return false;
            var state = level.getBlockState(q);
            return state.getFluidState().isEmpty() && state.isCollisionShapeFullBlock(level, q);
        });
        var safe = new LinkedHashSet<BlockPos>();
        for (var p : proposals) {
            if (p.getY() <= SkyforgeClusterLake.Y - 8 - SHELL - 1
                    && level.getBlockState(p).is(Blocks.STONE) && buffered(p, solid)) safe.add(p);
        }
        var plan = select(safe, p -> lake.contains(new BlockPos(p.getX(), SkyforgeClusterLake.Y, p.getZ())));
        if (plan.size() < 64) {
            throw new IllegalStateException("No substantial enclosed cave: proposals=" + proposals.size()
                    + ", safe=" + safe.size() + ", connected=" + plan.size());
        }
        var written = new HashSet<BlockPos>();
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        try {
            for (var p : plan) {
                if (!level.setBlock(p, Blocks.CAVE_AIR.defaultBlockState(), flags)) {
                    throw new IllegalStateException("Cave write rejected at " + p);
                }
                written.add(p);
            }
        } catch (RuntimeException failure) {
            for (var p : written) level.setBlock(p, Blocks.STONE.defaultBlockState(), flags);
            throw failure;
        }
        cells = Set.copyOf(written);
        lake.setDirty();
        proposals.clear();
        finished = true;
        return true;
    }

    static boolean buffered(BlockPos pos, Predicate<BlockPos> solid) {
        for (int dx = -SHELL; dx <= SHELL; dx++) {
            for (int dy = -SHELL; dy <= SHELL; dy++) {
                int span = SHELL - Math.abs(dx) - Math.abs(dy);
                for (int dz = -span; dz <= span; dz++) {
                    if (!solid.test(pos.offset(dx, dy, dz))) return false;
                }
            }
        }
        return true;
    }

    static Set<BlockPos> largest(Set<BlockPos> candidates) {
        return select(candidates, p -> false);
    }

    static Set<BlockPos> select(Set<BlockPos> candidates, Predicate<BlockPos> belowLake) {
        var remaining = new LinkedHashSet<>(candidates);
        Set<BlockPos> best = Set.of();
        long bestOverlap = 0;
        while (!remaining.isEmpty()) {
            var component = new HashSet<BlockPos>();
            var queue = new ArrayDeque<BlockPos>();
            queue.add(remaining.removeFirst());
            while (!queue.isEmpty()) {
                var p = queue.remove();
                component.add(p);
                for (var d : Direction.values()) {
                    var next = p.relative(d);
                    if (remaining.remove(next)) queue.add(next);
                }
            }
            long overlap = component.size() >= 64 ? component.stream().filter(belowLake).count() : 0;
            if (overlap > bestOverlap || (overlap == bestOverlap && component.size() > best.size())) {
                best = component;
                bestOverlap = overlap;
            }
        }
        return best;
    }

    void verify(ServerLevel level, SkyforgeClusterLake lake) {
        if (cells.size() < 64 || largest(cells).size() != cells.size()) {
            throw new IllegalStateException("Missing or disconnected Basin cave");
        }
        long digest = 0xcbf29ce484222325L;
        int belowLake = 0;
        BlockPos witness = null;
        for (long key : saved()) {
            var pos = BlockPos.of(key);
            if (!level.getBlockState(pos).is(Blocks.CAVE_AIR) || !buffered(pos, q -> {
                if (cells.contains(q)) return true;
                var state = level.getBlockState(q);
                return state.getFluidState().isEmpty() && state.isCollisionShapeFullBlock(level, q);
            })) throw new IllegalStateException("Dry cave or shell lost at " + pos);
            if (lake.contains(new BlockPos(pos.getX(), SkyforgeClusterLake.Y, pos.getZ()))) belowLake++;
            if (cells.contains(pos.above()) && !cells.contains(pos.below())) witness = pos;
            digest = (digest ^ key) * 0x100000001b3L;
        }
        if (witness == null) throw new IllegalStateException("No two-block standing space");
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("caveCells", cells.size(),
                "caveDigest", Long.toUnsignedString(digest), "caveBelowLake", belowLake,
                "caveStandingSpace", witness.toShortString()));
    }
}
