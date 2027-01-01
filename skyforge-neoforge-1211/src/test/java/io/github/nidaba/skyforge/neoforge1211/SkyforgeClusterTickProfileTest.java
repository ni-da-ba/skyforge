package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.junit.jupiter.api.Test;

final class SkyforgeClusterTickProfileTest {
    @Test
    void missingCountersAndMeasurementSkewDoNotInventWaits() {
        assertEquals(-1L, SkyforgeClusterTickProfile.delta(-1, 5));
        assertEquals(-1L, SkyforgeClusterTickProfile.delta(9, 2));
        assertEquals(6L, SkyforgeClusterTickProfile.delta(9, 15));
        var result = new HashMap<String, Object>();
        new SkyforgeClusterTickProfile.Tick(1, 3000, 1000, 4000, 1, 2, "Other", 0, 2, 2000).record(result, "a");
        assertEquals(2L, result.get("aWaterSpanUs"));
        assertEquals(0L, result.get("aNonCpuUs"));
        new SkyforgeClusterTickProfile.Tick(2, 3000, 1000, -1, -1, -1, "Other", 0, 0, 0).record(result, "b");
        assertEquals(-1L, result.get("bCpuUs"));
        assertEquals(-1L, result.get("bNonCpuUs"));
    }

    @Test
    void populationAlwaysFinishesAnOriginAndYieldsAtEitherLimit() {
        assertEquals(false, SkyforgeClusterTickProfile.yieldPopulation(0, 60_000_000L));
        assertEquals(true, SkyforgeClusterTickProfile.yieldPopulation(1, 30_000_000L));
        assertEquals(false, SkyforgeClusterTickProfile.yieldPopulation(5, 29_999_999L));
        assertEquals(true, SkyforgeClusterTickProfile.yieldPopulation(6, 1L));
    }

    @Test
    void nearestRanksAndStrictOverrunsUseNanosecondsBeforeRounding() {
        var result = new HashMap<String, Object>();
        var times = new ArrayList<Long>();
        for (long i = 100; i > 0; i--) times.add(i * 1_000_000L);
        SkyforgeClusterTickProfile.summarize(result, "test", times);
        for (int rank : new int[]{50, 95, 99, 100})
            assertEquals(rank * 1000L, result.get("testP" + rank + "Us"));
        assertEquals(50L, result.get("testOver50"));
        assertEquals(0L, result.get("testOver100"));
        SkyforgeClusterTickProfile.summarize(result, "one", new ArrayList<>(List.of(50_000_001L)));
        assertEquals(1L, result.get("oneOver50"));
        assertThrows(IllegalStateException.class, () -> SkyforgeClusterTickProfile.summarize(result, "empty", List.of()));
    }
}
