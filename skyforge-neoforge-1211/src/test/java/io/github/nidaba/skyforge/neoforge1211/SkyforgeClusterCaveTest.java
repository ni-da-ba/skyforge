package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

final class SkyforgeClusterCaveTest {
    @Test
    void prefersSubstantialNativeOverlapWithoutJoiningSeparateComponents() {
        var candidates = new java.util.LinkedHashSet<BlockPos>();
        for (int x = 0; x < 90; x++) candidates.add(new BlockPos(x, 215, 0));
        for (int x = 0; x < 64; x++) candidates.add(new BlockPos(x, 224, 0));
        for (int x = 0; x < 20; x++) candidates.add(new BlockPos(x, 200, 0));
        var selected = SkyforgeClusterCave.select(candidates, p -> p.getY() == 200
                || (p.getY() == 224 && p.getX() < 5));
        assertEquals(64, selected.size());
        assertTrue(selected.stream().allMatch(p -> p.getY() == 224));
    }

    @Test
    void protectsRoofFloorAndOffsetLeaksIncludingAcrossChunkBoundaries() {
        var p = new BlockPos(15, 220, -1);
        for (var hole : Set.of(p, p.above(3), p.below(2), p.offset(1, 1, 1), p.east(3))) {
            assertFalse(SkyforgeClusterCave.buffered(p, q -> !hole.equals(q)));
        }
        assertTrue(SkyforgeClusterCave.buffered(p, q -> !q.equals(p.above(4))));
    }

    @Test
    void separatesCornerContactsButJoinsAcrossChunks() {
        var p = new BlockPos(15, 220, -1);
        var diagonal = p.offset(2, 1, 0);
        var candidates = Set.of(p, p.east(), p.below(), diagonal, diagonal.above());
        assertEquals(Set.of(p, p.east(), p.below()), SkyforgeClusterCave.largest(candidates));
        assertTrue(SkyforgeClusterCave.largest(Set.of()).isEmpty());
    }
}
