package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class SkyforgePersistentBiomePresentationStageTest {
    @Test
    void reviewFilterIncludesFirstFreeAirAndNegativeQuartBoundaries() {
        for (int bottom = -12; bottom <= 12; bottom++) {
            for (int top = bottom; top <= 16; top++) {
                var support = new SkyforgePersistentBiomePresentationStage.QuartSupport();
                assertFalse(support.mayIntersect(0));
                support.include(new SkyforgeExactVoxelSupportBounds.ColumnRange(bottom, top));
                for (int q = -5; q <= 6; q++) {
                    boolean expected = false;
                    for (int y = bottom; y <= top; y++) {
                        expected |= Math.floorDiv(y, 4) == q || Math.floorDiv(y + 1, 4) == q;
                    }
                    assertEquals(expected, support.mayIntersect(q));
                }
            }
        }
    }

    @Test
    void slopedQuartAdmitsBothExtremesForExactInspection() {
        var support = new SkyforgePersistentBiomePresentationStage.QuartSupport();
        support.include(new SkyforgeExactVoxelSupportBounds.ColumnRange(8, 15));
        support.include(new SkyforgeExactVoxelSupportBounds.ColumnRange(-12, -10));
        assertTrue(support.mayIntersect(-3));
        assertTrue(support.mayIntersect(4));
        assertFalse(support.mayIntersect(-4));
        assertFalse(support.mayIntersect(5));
    }
}
