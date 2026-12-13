package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

final class SkyforgeClusterCaveContinuationTest {
    private static void column(Set<BlockPos> air, int x, int y, int height) {
        for (int i = 0; i < height; i++) air.add(new BlockPos(x, y + i, 0));
    }

    @Test
    void measuresFromNearestOriginalFootAndKeepsColumnsWhole() {
        var first = new HashSet<BlockPos>();
        for (int x = 0; x < 12; x++) column(first, x, 0, 3);
        var source = new HashSet<>(first);
        for (int x = 12; x < 24; x++) column(source, x, 1, 3);
        var extra = SkyforgeClusterCaveContinuation.grow(first, BlockPos.ZERO, source, 26);
        assertEquals(24, extra.size());
        var reach = SkyforgeClusterCaveContinuation.measure(first, extra, BlockPos.ZERO);
        assertEquals(8, reach.depth());
        assertEquals(new BlockPos(19, 1, 0), reach.end());
    }

    @Test
    void touchingVolumesWithoutJumpClearanceCannotConnect() {
        var first = new HashSet<BlockPos>();
        column(first, 0, 0, 2);
        var other = new HashSet<BlockPos>();
        column(other, 1, 1, 3);
        var source = new HashSet<>(first);
        source.addAll(other);
        assertTrue(SkyforgeClusterCaveContinuation.grow(first, BlockPos.ZERO, source, 768).isEmpty());
        assertNull(SkyforgeClusterCaveContinuation.measure(first, other, BlockPos.ZERO));
    }
}
