package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

final class SkyforgeClusterProviderPassageTest {
    @Test
    void geologyUsesTheSameTranslationAsNegativeSourceCaveLayers() {
        int shift = 170 - 62;
        assertEquals(255, SkyforgeClusterGeology.index(-17, 44, -1, shift, -64, 384 * 256));
        assertEquals(64 * 256, SkyforgeClusterGeology.index(-16, 108, 0, shift, -64, 384 * 256));
        assertEquals(-1, SkyforgeClusterGeology.index(0, 43, 0, shift, -64, 384 * 256));
        assertEquals(-1, SkyforgeClusterGeology.index(0, 428, 0, shift, -64, 384 * 256));
    }

    @Test
    void daylightRequiresARealWalkBelowCover() {
        var tunnel = new LinkedHashSet<BlockPos>();
        for (int x = 0; x <= 32; x++) {
            tunnel.add(new BlockPos(x, 0, 0));
            tunnel.add(new BlockPos(x, 1, 0));
        }
        var sky = java.util.Set.of(BlockPos.ZERO, new BlockPos(1, 0, 0));
        assertEquals(31, SkyforgeClusterDaylight.find(tunnel, sky).steps());
        tunnel.remove(new BlockPos(7, 1, 0));
        org.junit.jupiter.api.Assertions.assertNull(SkyforgeClusterDaylight.find(tunnel, sky));
    }

    @Test
    void rigidTranslationPreservesDryRunAcrossNegativeCoordinates() {
        var sample = new SkyforgeClusterProviderCaveSurvey.Sample(new ChunkPos(7, 3), -64);
        sample.visit(255, 4, false, false, false);
        for (int y = 3; y >= 1; y--) sample.visit(255, y, true, false, false);
        sample.visit(255, 0, false, false, false);
        var out = new LinkedHashSet<BlockPos>();
        SkyforgeClusterProviderPassage.collect(sample, new ChunkPos(-2, -1), 255, 90, p -> true, out);
        assertEquals(java.util.Set.of(new BlockPos(-17, 91, -1), new BlockPos(-17, 92, -1),
                new BlockPos(-17, 93, -1)), out);
        assertTrue(SkyforgeClusterHubCaves.inWindow(new ChunkPos(-4, -4), -1, -1));
        assertTrue(!SkyforgeClusterHubCaves.inWindow(new ChunkPos(4, 4), -1, -1));
    }

    @Test
    void keepsLongNativePassagesAndSeparateNeighboursWithoutInventingLinks() {
        var networks = new SkyforgeClusterHubCaves.Networks();
        var expected = new LinkedHashSet<BlockPos>();
        for (int z : new int[]{0, 24}) {
            var air = new LinkedHashSet<BlockPos>();
            for (int x = 0; x < 100; x++)
                for (int y = 0; y < 10; y++) air.add(new BlockPos(x, y, z));
            networks.consider(air);
            expected.addAll(air);
        }
        var selected = networks.select();
        assertEquals(expected, selected);
        assertEquals(2, SkyforgeClusterHubCaves.systems(selected));
        assertEquals(99, SkyforgeClusterCaveRoute.best(selected).span());
    }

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
