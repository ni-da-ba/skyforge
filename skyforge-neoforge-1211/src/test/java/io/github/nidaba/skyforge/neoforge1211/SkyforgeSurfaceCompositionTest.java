package io.github.nidaba.skyforge.neoforge1211;

import static io.github.nidaba.skyforge.neoforge1211.MinecraftNativeSurfaceTopAdapter.composedTop;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

final class SkyforgeSurfaceCompositionTest {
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
