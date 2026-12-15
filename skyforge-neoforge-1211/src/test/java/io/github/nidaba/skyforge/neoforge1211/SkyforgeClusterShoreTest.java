package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

final class SkyforgeClusterShoreTest {
    @Test
    void preservesCavityAndSeparatesSplashRockFromShallowSediment() {
        var p = new BlockPos(15, 229, -1);
        var water = new HashSet<BlockPos>();
        var cave = new HashSet<BlockPos>();
        for (int i = 0; i <= 6; i++) {
            var q = p.east(i);
            water.add(q);
            cave.add(q.above());
            cave.add(q.above(2));
            cave.add(q.north().above());
            cave.add(q.north().above(2));
        }
        water.add(p.east(6).below());
        cave.addAll(water);
        var column = Set.of(p.above(), p.above(2), p.above(3), p.above(4));
        cave.addAll(column);
        var spring = new SkyforgeClusterCascade(p.above(4), column);
        var plan = SkyforgeClusterShore.plan(cave, water, spring);
        assertEquals(SkyforgeClusterShore.Material.TUFF, plan.get(p.below()));
        assertEquals(SkyforgeClusterShore.Material.CLAY, plan.get(p.east(5).below()));
        assertEquals(SkyforgeClusterShore.Material.MOSS, plan.get(p.east().north()));
        assertFalse(plan.containsKey(p.east(6).below(2)));
        assertFalse(plan.containsKey(p.east(6).north()));
        assertTrue(plan.keySet().stream().noneMatch(cave::contains));
        assertTrue(SkyforgeClusterShore.plan(cave, water, SkyforgeClusterCascade.NONE).isEmpty());
    }
}
