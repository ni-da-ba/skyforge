package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

final class SkyforgeClusterCascadeTest {
    @Test
    void connectsRoofToWaterAcrossChunkBoundaryWithoutReplacingPool() {
        var base = new BlockPos(15, 229, -1);
        var cave = new HashSet<BlockPos>();
        for (int i = 0; i <= 6; i++) {
            cave.add(base.above(i));
            cave.add(base.east().above(i));
        }
        var result = SkyforgeClusterCascade.select(cave, Set.of(base), p -> true);
        assertEquals(base.above(6), result.source());
        assertEquals(6, result.column().size());
        assertFalse(result.column().contains(base));
        assertEquals(SkyforgeClusterCascade.NONE,
                SkyforgeClusterCascade.select(cave, Set.of(base), p -> !p.equals(base.above(5))));
        cave.add(base.west().above(3));
        assertEquals(SkyforgeClusterCascade.NONE, SkyforgeClusterCascade.select(cave, Set.of(base), p -> true));
    }

    @Test
    void neverStartsInMidairOrDropsToDryFloor() {
        var base = BlockPos.ZERO;
        var cave = new HashSet<BlockPos>();
        for (int i = 0; i <= 13; i++) {
            cave.add(base.above(i));
            cave.add(base.north().above(i));
        }
        assertEquals(SkyforgeClusterCascade.NONE, SkyforgeClusterCascade.select(cave, Set.of(base), p -> true));
        assertEquals(SkyforgeClusterCascade.NONE, SkyforgeClusterCascade.select(cave, Set.of(), p -> true));
    }
}
