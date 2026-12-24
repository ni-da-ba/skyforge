package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class SkyforgeIslandReliefTest {
    private final SkyforgeIslandRelief valley = SkyforgeIslandRelief.Landscape.VALLEY.policy(236, 104, 72);

    @Test
    void identicalSourceAndFootprintRespondToRequestedLandscape() {
        int previous = 244;
        for (int member : new int[]{0, 2, 3, 4}) {
            var policy = SkyforgeClusterSummits.landscape(member).policy(236, 104, 72);
            int peak = policy.adapt(308, 80, 180);
            assertTrue(peak > previous);
            assertTrue(peak <= 236 + Math.round(policy.maxRise()));
            assertTrue(policy.adapt(308, 10, 180) < peak);
            for (int y = 210; y <= 244; y++) assertEquals(y, policy.adapt(y, 15, 180));
            assertEquals(280, policy.adapt(308, 3, 280));
            previous = peak;
        }
    }

    @Test
    void keepsWetGroundBanksRimAndShell() {
        for (int y = 100; y <= 244; y++) assertEquals(y, valley.adapt(y, 16, 80));
        assertEquals(257, valley.adapt(257, 1, 210));
        assertEquals(280, valley.adapt(473, 10, 280));
        assertEquals(72, valley.maxRise(), 0.0);
        assertEquals(48, SkyforgeIslandRelief.Landscape.VALLEY.policy(236, 64, 72).maxRise(), 0.0);
        assertThrows(IllegalArgumentException.class, () -> SkyforgeIslandRelief.Landscape.VALLEY.policy(236, 64, 8));
    }

    @Test
    void limitsRiseWithClearanceWithoutInvertingSlopesOrClippingEveryPeakTogether() {
        for (int d = 2; d <= 160; d++) {
            for (int y = 245; y <= 512; y++) {
                int top = valley.adapt(y, d, 200);
                assertTrue(top <= Math.min(y, Math.min(244 + d - 1, 308)));
                assertTrue(top >= valley.adapt(y - 1, d, 200));
                if (d > 2) {
                    int previous = valley.adapt(y, d - 1, 200);
                    assertTrue(top >= previous && top <= previous + 1);
                }
            }
        }
        assertTrue(valley.adapt(473, 80, 200) > valley.adapt(350, 80, 200));
        assertTrue(valley.adapt(473, 80, 200) > valley.adapt(473, 32, 200));
    }
}
