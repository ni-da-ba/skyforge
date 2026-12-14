package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

final class SkyforgeClusterCavePoolTest {
    @Test
    void shorelineStopsAtRockAndWaterCannotSupportADryWalk() {
        var p = new BlockPos(15, 228, -1);
        var bank = p.east().above(2);
        var passage = new HashSet<>(Set.of(p, p.above(), p.above(2), p.above(3),
                bank, bank.above(), bank.east(), bank.east().above()));
        var water = SkyforgeClusterCavePool.shallow(passage);
        assertEquals(Set.of(p, p.above()), water);
        assertEquals(Set.of(bank), SkyforgeClusterCavePool.banks(passage, water));
        assertEquals(1, SkyforgeClusterCaveRoute.distance(passage, water, bank, bank.east()));
        assertEquals(-1, SkyforgeClusterCaveRoute.distance(passage, water, bank, p.above(2)));
        assertEquals(-1, SkyforgeClusterCaveRoute.distance(passage, water, p, p));
        passage.remove(bank.above());
        assertTrue(SkyforgeClusterCavePool.banks(passage, water).isEmpty());
    }

    @Test
    void cannotCrossAnAirSaddleOrCornerContact() {
        var bottom = new BlockPos(15, 229, -1);
        var pocket = new HashSet<BlockPos>();
        for (int i = 0; i <= 4; i++) pocket.add(bottom.above(i));
        pocket.add(bottom.east().above(3));
        pocket.add(bottom.east(2).above(3));
        pocket.add(bottom.east(2).above(2));
        pocket.add(bottom.east().north().above(2));
        assertEquals(Set.of(bottom, bottom.above(), bottom.above(2)),
                SkyforgeClusterCavePool.fill(pocket, p -> true));
        assertTrue(SkyforgeClusterCavePool.fill(pocket, p -> p.getX() < 17).isEmpty());
    }

    @Test
    void needsAirAboveAndFillsConnectedColumnsAcrossChunks() {
        var p = new BlockPos(-1, 0, 0);
        assertTrue(SkyforgeClusterCavePool.fill(Set.of(p, p.above()), q -> true).isEmpty());
        assertEquals(Set.of(p, p.above(), p.east(), p.east().above()),
                SkyforgeClusterCavePool.fill(Set.of(p, p.above(), p.above(2), p.east(), p.east().above()), q -> true));
    }
}
