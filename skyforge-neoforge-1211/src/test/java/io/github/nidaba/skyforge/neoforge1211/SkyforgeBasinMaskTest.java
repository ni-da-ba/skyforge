package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

final class SkyforgeBasinMaskTest {
    @Test
    void requiresConnectedSurfaceAndContinuousDepthAtTheCaveDatum() {
        int y = SkyforgeClusterLake.Y;
        var mask = new HashSet<Long>();
        for (int x = 390; x < 394; x++) {
            for (int z = -34; z < -30; z++) mask.add(BlockPos.asLong(x, y, z));
        }
        assertTrue(SkyforgeClusterLake.validBasin(mask));
        mask.add(BlockPos.asLong(390, y - 2, -34));
        assertFalse(SkyforgeClusterLake.validBasin(mask));
        mask.add(BlockPos.asLong(390, y - 1, -34));
        assertTrue(SkyforgeClusterLake.validBasin(mask));
        mask.add(BlockPos.asLong(410, y, -34));
        assertFalse(SkyforgeClusterLake.validBasin(mask));
    }
}
