package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

final class SkyforgeSurfaceCompositionTest {
    private static int composedTop(int original, double upper, double relief, double weight) {
        return (int) Math.ceil(MinecraftNativeSurfaceTopAdapter.composedBoundary(original, upper, relief, weight)) - 1;
    }

    @Test
    void sameBankErosionUsesTheRemainingFractionAndRespectsShell() {
        int[] tile = new int[225];
        for (int i = 0; i < tile.length; i++) tile[i] = i % 15 < 7 ? (62 << 8) + 1 : 63 << 8;
        assertEquals(1, SkyforgeClusterFormation.cut(tile, 112, 15, 280, 230, 0.1, 210, 280.25));
        assertEquals(0, SkyforgeClusterFormation.cut(tile, 112, 15, 280, 230, 0.1, 210, 280.75));
        assertEquals(0, SkyforgeClusterFormation.cut(tile, 112, 15, 280, 275, 1, 210, 280.25));
    }

    @Test
    void oppositeGradientsCancelAcrossBlockAndChunkBoundaries() {
        for (int x = -48; x <= 48; x++) {
            double upper = 210.25 + x * 0.25;
            assertEquals(210, composedTop((int) Math.ceil(upper) - 1, upper, -x * 1.25, 0.5));
        }
    }

    @Test
    void strictBoundaryAndSaturationRespectOriginalSupport() {
        assertEquals(209, composedTop(209, 210, 80, 0));
        assertEquals(273, composedTop(209, 210, 1000, 1));
        assertEquals(145, composedTop(209, 210, -1000, 1));
        assertEquals(196, composedTop(192, 210.5, 10, 1));
        assertEquals(-1, composedTop(-1, 0, 0, 1));
    }
}
