package io.github.nidaba.skyforge.neoforge1211;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** Read-only hub measurements. Large steps and thin edges can be intentional. */
final class SkyforgeClusterShell {
    record Column(int low, int high) {
        Column {
            if (low > high) throw new IllegalStateException("Inverted island envelope");
        }
    }

    static void audit(ServerLevel level, String label, Set<Long> keys) {
        var columns = new HashMap<Long, Column>();
        for (long key : keys)
            SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(key)).orElseThrow().shellColumns(columns);
        int rim = 0, thin = 0, maxBottom = 0, maxTop = 0, detached = 0, open = 0;
        for (var entry : columns.entrySet()) {
            var p = BlockPos.of(entry.getKey());
            var c = entry.getValue();
            var chunk = level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
            if (chunk == null) throw new IllegalStateException("Missing shell chunk " + p);
            if (chunk.getBlockState(p.atY(c.low())).isAir()) open++;
            int neighbours = 0;
            for (var direction : Direction.Plane.HORIZONTAL) {
                var other = columns.get(p.relative(direction).asLong());
                if (other == null) continue;
                neighbours++;
                if (direction == Direction.WEST || direction == Direction.NORTH) continue;
                if (other.low() > c.high() || c.low() > other.high()) detached++;
                maxBottom = Math.max(maxBottom, Math.abs(c.low() - other.low()));
                maxTop = Math.max(maxTop, Math.abs(c.high() - other.high()));
            }
            if (neighbours < 4) {
                rim++;
                if (c.high() == c.low()) thin++;
            }
        }
        String prefix = label + "Shell";
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(prefix + "Columns", columns.size(),
                prefix + "Rim", rim, prefix + "SingleLayerRim", thin, prefix + "MaxBottomStep", maxBottom,
                prefix + "MaxTopStep", maxTop, prefix + "DisjointEdges", detached, prefix + "MissingBottom", open));
    }
}
