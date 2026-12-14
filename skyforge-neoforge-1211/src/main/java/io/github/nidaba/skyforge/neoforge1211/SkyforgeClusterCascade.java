package io.github.nidaba.skyforge.neoforge1211;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

/** One static wall spring in the reviewed provider passage. No excavation or inferred aquifer. */
record SkyforgeClusterCascade(BlockPos source, Set<BlockPos> column) {
    static final SkyforgeClusterCascade NONE = new SkyforgeClusterCascade(null, Set.of());

    static SkyforgeClusterCascade select(Set<BlockPos> passage, Set<BlockPos> pool,
            Predicate<BlockPos> available) {
        var best = NONE;
        for (var landing : pool.stream().sorted(Comparator.comparingLong((BlockPos p) -> p.asLong())).toList()) {
            var foot = landing.above();
            if (pool.contains(foot) || !passage.contains(foot)) continue;
            var run = new HashSet<BlockPos>();
            var p = foot;
            while (passage.contains(p) && !pool.contains(p) && available.test(p) && run.size() < 12) {
                run.add(p);
                p = p.above();
            }
            // Reach a real roof. Never terminate in midair at the height limit.
            if (passage.contains(p) || run.size() < 4 || run.size() <= best.column.size()) continue;
            for (var d : Direction.Plane.HORIZONTAL) {
                if (run.stream().anyMatch(q -> passage.contains(q.relative(d)))) continue;
                if (run.stream().anyMatch(q -> !passage.contains(q.relative(d.getOpposite())))) continue;
                best = new SkyforgeClusterCascade(p.below(), Set.copyOf(run));
                break;
            }
        }
        return best;
    }

    BlockState state(BlockPos p) {
        var water = Blocks.WATER.defaultBlockState();
        return p.equals(source) ? water : water.setValue(LiquidBlock.LEVEL, 8);
    }
}
