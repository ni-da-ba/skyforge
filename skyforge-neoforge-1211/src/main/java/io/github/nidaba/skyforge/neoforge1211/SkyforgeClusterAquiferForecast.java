package io.github.nidaba.skyforge.neoforge1211;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

/** Acceptance probe only. No level, chunk reads, or authority over placement. */
final class SkyforgeClusterAquiferForecast {
    private record Column(int bottom, int top) {}
    private final Map<Long, Column> columns = new HashMap<>();
    private final Map<Long, SkyforgeClusterProviderCaveSurvey.Sample> tiles = new TreeMap<>();
    private final SkyforgeClusterAquifer raw = new SkyforgeClusterAquifer();
    private final SkyforgeClusterAquifer sealed = new SkyforgeClusterAquifer();
    private Set<BlockPos> dry;
    private long planNanos;
    private SkyforgeClusterAquiferForecast interior;

    void shapedColumn(int x, int z, int bottom, int top, boolean inside) {
        if (interior == null) interior = new SkyforgeClusterAquiferForecast();
        column(x, z, bottom, top);
        if (inside) interior.column(x, z, bottom, top);
    }

    void compareShell(Set<Long> keys) {
        var actual = new HashMap<Long, SkyforgeClusterShell.Column>();
        for (long key : keys)
            SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(key)).orElseThrow().shellColumns(actual);
        long missing = 0, bottom = 0, top = 0;
        for (var e : actual.entrySet()) {
            var c = columns.get(e.getKey());
            if (c == null) { missing++; continue; }
            if (c.bottom != e.getValue().low()) bottom++;
            if (c.top != e.getValue().high()) top++;
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("shadowColumns", columns.size(),
                "shadowInteriorColumns", interior.columns.size(), "shadowMissingColumns", missing,
                "shadowExtraColumns", columns.size() - actual.size() + missing,
                "shadowBottomErrors", bottom, "shadowTopErrors", top));
    }

    void column(int x, int z, int bottom, int top) {
        columns.put(BlockPos.asLong(x, 0, z), new Column(bottom, top));
    }

    void tile(ChunkPos chunk, SkyforgeClusterProviderCaveSurvey.Sample sample) {
        tiles.put(chunk.toLong(), sample);
    }

    // Collapse each vertical line in the Manhattan shell to its two endpoints.
    boolean buried(BlockPos pos) {
        int radius = SkyforgeClusterCave.SHELL;
        for (int dx = -radius; dx <= radius; dx++) {
            int width = radius - Math.abs(dx);
            for (int dz = -width; dz <= width; dz++) {
                int span = width - Math.abs(dz);
                var c = columns.get(BlockPos.asLong(pos.getX() + dx, 0, pos.getZ() + dz));
                if (c == null || c.bottom > pos.getY() - span || c.top < pos.getY() + span) return false;
            }
        }
        return true;
    }

    void finish(int shift) {
        if (interior != null) {
            interior.tiles.putAll(tiles);
            interior.finish(shift);
        }
        long start = System.nanoTime();
        var candidates = new LinkedHashSet<BlockPos>();
        var cuts = new LinkedHashSet<BlockPos>();
        tiles.forEach((key, sample) -> {
            var chunk = new ChunkPos(key);
            SkyforgeClusterSourceCarvers.collect(sample, chunk, shift,
                    p -> SkyforgeClusterSourceCarvers.outsideSpawn(p) && buried(p), cuts);
            for (int i = 0; i < 256; i++) {
                raw.collect(sample, chunk, i, shift, this::buried);
                SkyforgeClusterProviderPassage.collectVolume(sample, chunk, i, shift, this::buried, candidates);
            }
        });
        tiles.clear();
        var networks = new SkyforgeClusterHubCaves.Networks();
        while (!candidates.isEmpty())
            networks.consider(SkyforgeClusterProviderPassage.take(candidates, Integer.MAX_VALUE));
        dry = networks.select();
        SkyforgeClusterSourceCarvers.integrate(dry, cuts, null);
        sealed.water.addAll(raw.water);
        sealed.head.addAll(raw.head);
        sealed.seal(dry);
        planNanos = System.nanoTime() - start;
    }

    static void measure(Map<String, Long> report, String key, Set<BlockPos> predicted, Set<BlockPos> actual) {
        long hits = predicted.stream().filter(actual::contains).count();
        report.put(key + "Predicted", (long) predicted.size());
        report.put(key + "Hits", hits);
        report.put(key + "Extra", predicted.size() - hits);
        report.put(key + "Missed", actual.size() - hits);
    }

    void compare(SkyforgeClusterAquifer actual, Set<BlockPos> air) {
        var report = new TreeMap<String, Long>();
        report.put("shadowInteriorNanos", interior.planNanos);
        measure(report, "shadowInteriorWater", interior.sealed.water, actual.water);
        measure(report, "shadowInteriorHead", interior.sealed.head, actual.head);
        measure(report, "shadowInteriorDry", interior.dry, air);
        measure(report, "shadowInteriorRaw", interior.raw.water, actual.water);
        report.put("shadowPlanNanos", planNanos);
        measure(report, "shadowWater", sealed.water, actual.water);
        measure(report, "shadowHead", sealed.head, actual.head);
        measure(report, "shadowDry", dry, air);
        measure(report, "shadowRaw", raw.water, actual.water);
        // Diagnostic only. Isolate errors attributable to the predicted dry network.
        raw.seal(air);
        measure(report, "shadowSealDiff", raw.water, sealed.water);
        measure(report, "shadowResealed", raw.water, actual.water);
        SkyforgeAutomatedAcceptanceHarness.record(report);
    }
}
