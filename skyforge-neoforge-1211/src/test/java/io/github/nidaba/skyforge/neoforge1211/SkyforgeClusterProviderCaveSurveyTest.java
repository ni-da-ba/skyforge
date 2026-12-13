package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

final class SkyforgeClusterProviderCaveSurveyTest {
    @Test
    void excludesSkyAndOceanAndSeparatesFluidsBelowRoof() {
        var sample = new SkyforgeClusterProviderCaveSurvey.Sample(new ChunkPos(-1, -2), -64);
        sample.visit(17, 50, true, false, false);
        sample.visit(17, 49, false, true, false);
        sample.visit(17, 48, false, false, false);
        sample.visit(17, 32, true, false, false);
        sample.visit(17, 31, false, true, false);
        sample.visit(17, 0, true, false, false);
        sample.visit(17, -1, true, false, false);
        sample.visit(17, -2, false, true, true);
        assertEquals(1, sample.wet);
        assertEquals(1, sample.lava);
        assertEquals(1, sample.shallow);
        assertEquals(1, sample.middle);
        assertEquals(1, sample.deep);
        var air = new HashSet<BlockPos>();
        sample.project(100, p -> true, air);
        assertEquals(Set.of(new BlockPos(-15, 132, -31), new BlockPos(-15, 100, -31),
                new BlockPos(-15, 99, -31)), air);
    }

    @Test
    void rigidShiftPreservesCrossChunkRouteUntilShellExcludesPassage() {
        var air = new HashSet<BlockPos>();
        var clipped = new HashSet<BlockPos>();
        for (int x = -2; x <= 1; x++) {
            var sample = new SkyforgeClusterProviderCaveSurvey.Sample(new ChunkPos(x >> 4, 0), -64);
            sample.visit(x & 15, 5, false, false, false);
            sample.visit(x & 15, 1, true, false, false);
            sample.visit(x & 15, 0, true, false, false);
            sample.project(30, p -> true, air);
            sample.project(30, p -> SkyforgeClusterCave.buffered(p, q -> q.getX() < 3), clipped);
        }
        assertEquals(3, SkyforgeClusterCaveRoute.best(air).span());
        assertEquals(1, SkyforgeClusterCaveRoute.best(clipped).span());
    }
}
