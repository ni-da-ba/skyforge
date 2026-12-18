package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

final class SkyforgeCorridorTest {
    private static final int WET = (59 << 8) | 4;

    private static int cut(int[] tile, int x, int minimum, double influence) {
        return SkyforgeClusterFormation.corridorCut(tile, 7 * 15 + x, 15, 220, minimum, influence, 190, 220.5);
    }

    @Test
    void rejectsDisconnectedOrIncompatibleWaterAndIncompleteSupport() {
        var tile = new int[225];
        for (int i = 0; i < tile.length; i += 2) tile[i] = WET;
        assertEquals(0, cut(tile, 7, 100, 1));
        for (int i = 1; i < tile.length; i += 2) tile[i] = WET + (4 << 8);
        assertEquals(0, cut(tile, 7, 100, 1));
        Arrays.fill(tile, WET);
        assertEquals(5, cut(tile, 7, 100, 1));
        assertEquals(1, cut(tile, 7, 214, 1));
        assertEquals(0, cut(tile, 7, 100, 0));
        tile[0] = Integer.MIN_VALUE;
        assertEquals(0, cut(tile, 7, 100, 1));
    }

    @Test
    void continuousBedAcrossNegativeChunkSeamCutsCenterMoreThanBank() {
        MinecraftNativeSurfaceSnapshot.ProviderSurfaceHeightSampler sampler =
                (x, z) -> z >= 4 && z <= 10 ? WET : 65 << 8;
        int left = 0;
        for (int cx : new int[]{-1, 0}) {
            var tile = MinecraftNativeSurfaceSnapshot.sampleProviderHeightHalo(new ChunkPos(cx, 0), sampler);
            int x = cx == -1 ? 15 : 0;
            int center = MinecraftNativeSurfaceSnapshot.profileHeightIndex(x, 7);
            int bank = MinecraftNativeSurfaceSnapshot.profileHeightIndex(x, 3);
            int depth = SkyforgeClusterFormation.corridorCut(tile, center, 30, 220, 100, 1, 190, 220.5);
            assertTrue(depth > SkyforgeClusterFormation.corridorCut(tile, bank, 30, 220, 100, 1, 190, 220.5));
            if (cx == -1) left = depth;
            else assertEquals(left, depth);
        }
    }
}
