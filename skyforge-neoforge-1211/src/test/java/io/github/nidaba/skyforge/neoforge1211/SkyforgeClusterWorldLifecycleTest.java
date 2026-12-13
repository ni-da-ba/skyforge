package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.Set;
import org.junit.jupiter.api.Test;

final class SkyforgeClusterWorldLifecycleTest {
    private static Field field(String name) throws ReflectiveOperationException {
        var f = SkyforgeNeoForge1211BiomePopulationDevRuntime.class.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    @Test
    @SuppressWarnings("unchecked")
    void nextServerCanRevisitTheSameForestCoordinates() throws ReflectiveOperationException {
        var queue = (Set<Long>) field("reviewCatchup").get(null);
        var scanned = (Set<Long>) field("scannedProofChunks").get(null);
        var warm = field("providerWarmupPrepared");
        var coordinator = field("surfaceEcologyCoordinator").get(null);
        try {
            warm.setBoolean(null, true);
            queue.add(24L);
            scanned.add(0L);
            field("providerBiomePreflightCursor").setInt(null, 128);
            SkyforgeNeoForge1211BiomePopulationDevRuntime.resetClusterWorld();
            assertFalse(warm.getBoolean(null));
            assertEquals(0, field("providerBiomePreflightCursor").getInt(null));
            assertTrue(queue.isEmpty());
            assertTrue(scanned.add(0L));
            assertNotSame(coordinator, field("surfaceEcologyCoordinator").get(null));
        } finally {
            SkyforgeNeoForge1211BiomePopulationDevRuntime.resetClusterWorld();
        }
    }
}
