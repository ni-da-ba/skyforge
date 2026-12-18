package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

final class SkyforgeWaterOverlapTest {
    @Test
    void groupsAcrossChunkEdgesButNotDiagonalsAndSeparatesDryFallbacks() {
        var audit = new SkyforgeWaterOverlap();
        var wet = new SkyforgeWaterOverlap.Source(2, (byte) 1, 2, 60, 200, 200, true, false, true);
        var dry = new SkyforgeWaterOverlap.Source(0, (byte) 0, 0, 64, 200, 200, false, false, true);
        for (int x = -32; x < 32; x++) audit.add(x, 0, x < 0 ? wet : dry, true, false);
        audit.add(32, 1, wet, true, false);
        audit.add(33, 1, wet, false, true);
        var data = audit.report("");
        assertEquals(64, data.get("Largest"));
        assertEquals(32, data.get("LargeWetDirt"));
        assertEquals(33, data.get("RiverDirt"));
        assertEquals(32, data.get("FallbackDirt"));
        assertEquals(1, data.get("WetWater"));
        assertThrows(IllegalStateException.class, () -> audit.add(0, 0, dry, false, false));
    }

    @Test
    void comparesMatchedRingsBeforeAndAfterCuts() {
        var audit = new SkyforgeWaterOverlap();
        for (int x = -8; x <= 8; x += 8) {
            for (int z = -8; z <= 8; z += 8) {
                boolean center = x == 0 && z == 0;
                audit.add(x, z, new SkyforgeWaterOverlap.Source(center ? 2 : 0, (byte) 0, 0,
                        center ? 60 : 62, 200, center ? 199 : 200, false, false, false), false, false);
            }
        }
        var data = audit.report("");
        assertEquals(1, data.get("WetLow"));
        assertEquals(0, data.getOrDefault("WetKept", 0));
        assertEquals(1, data.get("WetKeptAfterCut"));
        assertEquals(0, data.getOrDefault("DryRing", 0));
    }
}
