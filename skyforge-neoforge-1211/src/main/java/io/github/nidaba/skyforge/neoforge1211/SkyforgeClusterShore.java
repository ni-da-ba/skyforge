package io.github.nidaba.skyforge.neoforge1211;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Material-only treatment of the existing pool floor, splash zone and exposed bank. */
final class SkyforgeClusterShore {
    enum Material {
        CLAY, TUFF, MOSS;

        Block block() {
            return switch (this) {
                case CLAY -> Blocks.CLAY;
                case TUFF -> Blocks.TUFF;
                case MOSS -> Blocks.MOSS_BLOCK;
            };
        }
    }

    static Map<BlockPos, Material> plan(Set<BlockPos> cave, Set<BlockPos> pool, SkyforgeClusterCascade spring) {
        if (spring.column().isEmpty() || pool.isEmpty()) return Map.of();
        var impact = spring.source().below(spring.column().size());
        if (!pool.contains(impact)) return Map.of();
        var result = new HashMap<BlockPos, Material>();
        for (var p : pool) {
            int dx = p.getX() - impact.getX();
            int dz = p.getZ() - impact.getZ();
            int distance = dx * dx + dz * dz;
            // Leave deep stone visible beyond the spring. Fine sediment sits on
            // one-block shelves away from the impact, including sheltered corners.
            if (!cave.contains(p.below())) {
                if (distance <= 6) result.put(p.below(), Material.TUFF);
                else if (!pool.contains(p.above()) && distance >= 12) result.put(p.below(), Material.CLAY);
            }
            if (p.getY() != impact.getY()) continue;
            for (var d : Direction.Plane.HORIZONTAL) {
                var bank = p.relative(d);
                if (cave.contains(bank)) continue;
                if (distance <= 5) result.put(bank, Material.TUFF);
            }
        }
        // Prefer the exposed splash-side lip. A block must have open headroom
        // over the bank and a second bank neighbor to form a patch.
        var banks = SkyforgeClusterCavePool.banks(cave, pool);
        for (var feet : banks) {
            var lip = feet.below();
            if (lip.distManhattan(impact) > 5) continue;
            for (var d : Direction.Plane.HORIZONTAL) {
                var neighbor = feet.relative(d);
                if (banks.contains(neighbor) && neighbor.below().distManhattan(impact) <= 5) {
                    result.put(lip, Material.MOSS);
                    break;
                }
            }
        }
        for (var p : spring.column()) {
            if (p.getY() > impact.getY() + 3) continue;
            for (var d : Direction.Plane.HORIZONTAL) {
                var wall = p.relative(d);
                if (!cave.contains(wall)) result.put(wall, Material.TUFF);
            }
        }
        return Map.copyOf(result);
    }
}
