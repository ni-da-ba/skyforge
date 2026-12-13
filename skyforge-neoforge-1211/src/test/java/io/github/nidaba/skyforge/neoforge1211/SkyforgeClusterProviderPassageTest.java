package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

final class SkyforgeClusterProviderPassageTest {
    @Test
    void rejectsFluidFloorsAndPartialColumns() {
        var sample = new SkyforgeClusterProviderCaveSurvey.Sample(new ChunkPos(0, 0), -64);
        var out = new LinkedHashSet<BlockPos>();
        for (int i = 0; i < 3; i++) {
            sample.visit(i, 4, false, false, false);
            for (int y = 3; y >= 1; y--) sample.visit(i, y, true, false, false);
            sample.visit(i, 0, false, i == 0, false);
            SkyforgeClusterProviderPassage.collect(sample, i, 200,
                    p -> p.getX() != 1 || p.getY() != 201, out);
        }
        assertEquals(3, out.size());
        assertTrue(out.stream().allMatch(p -> p.getX() == 2));
    }

    @Test
    void boundedPatchDoesNotSplitVerticalRunsOrBridgeGaps() {
        var air = new LinkedHashSet<BlockPos>();
        for (int x = 0; x < 160; x++) {
            for (int y = 0; y < 5; y++) air.add(new BlockPos(x, y, 0));
        }
        air.add(new BlockPos(190, 0, 0));
        assertEquals(765, SkyforgeClusterProviderPassage.take(air).size());
        assertEquals(35, SkyforgeClusterProviderPassage.take(air).size());
        assertEquals(1, air.size());
    }
}
