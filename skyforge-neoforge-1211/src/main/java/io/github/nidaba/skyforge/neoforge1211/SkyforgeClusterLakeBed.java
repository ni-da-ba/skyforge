package io.github.nidaba.skyforge.neoforge1211;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Only the solid faces preflighted by the surface pool survey. No dry bank or cave writes. */
final class SkyforgeClusterLakeBed {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private static Map<BlockPos, Boolean> faces(Set<Long> water) {
        var faces = new HashMap<BlockPos, Boolean>();
        for (long key : water) {
            var p = BlockPos.of(key);
            for (var direction : Direction.values()) {
                if (direction == Direction.UP) continue;
                var q = p.relative(direction);
                if (!water.contains(q.asLong())) faces.merge(q, direction == Direction.DOWN, Boolean::logicalOr);
            }
        }
        return faces;
    }

    static Block material(BlockState state, boolean floor, int depth) {
        if (floor && (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) || state.is(Blocks.COARSE_DIRT))) {
            return depth <= 2 ? Blocks.CLAY : Blocks.DIRT;
        }
        return state.is(Blocks.DEEPSLATE) ? Blocks.STONE : state.getBlock();
    }

    static void finish(ServerLevel level, Set<Long> water, int y) {
        var original = new HashMap<BlockPos, BlockState>();
        try {
            faces(water).forEach((p, floor) -> {
                var state = level.getBlockState(p);
                var target = material(state, floor, y - p.getY());
                if (state.is(target)) return;
                original.put(p, state);
                if (!level.setBlock(p, target.defaultBlockState(), FLAGS)) {
                    throw new IllegalStateException("Lake bed write failed at " + p);
                }
            });
        } catch (RuntimeException failure) {
            original.forEach((p, state) -> level.setBlock(p, state, FLAGS));
            throw failure;
        }
    }

    static void verify(ServerLevel level, Set<Long> water, int y, String prefix) {
        var faces = faces(water);
        int clay = 0;
        long digest = 0xcbf29ce484222325L;
        for (var p : faces.keySet().stream().sorted().toList()) {
            var state = level.getBlockState(p);
            if (!state.is(material(state, faces.get(p), y - p.getY()))) {
                throw new IllegalStateException("Unfinished lake bed at " + p);
            }
            if (state.is(Blocks.CLAY)) clay++;
            digest = (digest ^ p.asLong()) * 0x100000001b3L;
            digest = (digest ^ state.getBlock().getDescriptionId().hashCode()) * 0x100000001b3L;
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(prefix + "Clay", clay,
                prefix + "Faces", faces.size(), prefix + "Digest", Long.toUnsignedString(digest)));
    }
}
