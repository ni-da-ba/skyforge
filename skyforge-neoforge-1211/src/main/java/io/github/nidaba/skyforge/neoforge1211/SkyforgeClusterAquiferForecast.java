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
    private final Map<BlockPos, String> rejected = new HashMap<>();
    private SkyforgeClusterAquifer admitted;
    private SkyforgeClusterAquifer mantle;
    private long mantleNanos;
    private SkyforgeClusterAquifer.SurveyPlan surveyPlan;
    private SkyforgeClusterWaterTrial trial;

    void stageTrial(net.minecraft.server.level.ServerLevel level) {
        if (trial != null) trial.stage(level);
    }

    SkyforgeClusterWaterTrial startTrial() {
        trial = new SkyforgeClusterWaterTrial(mantle.water);
        return trial;
    }

    SkyforgeClusterAquifer.SurveyPlan surveyPlan() { return surveyPlan; }

    // A raised provider column can leave the original authored soil deep underground.
    // Ask the original palette only for candidate cells. No destination state is available.
    void predictMantle(java.util.function.Predicate<BlockPos> soil) {
        long start = System.nanoTime();
        var failures = new HashMap<BlockPos, String>();
        for (var p : raw.water) if (soil.test(p)) failures.put(p, "Soil");
        for (var p : raw.head) if (soil.test(p)) failures.put(p, "Soil");
        mantle = replay(raw, failures, new HashMap<>());
        surveyPlan = new SkyforgeClusterAquifer.SurveyPlan(mantle);
        surveyPlan.sealForecast(mantle, dry);
        mantleNanos = System.nanoTime() - start;
    }

    void reject(BlockPos p, String reason) {
        if (raw.water.contains(p) || raw.head.contains(p)) rejected.put(p, reason);
    }

    void captureCandidates(SkyforgeClusterAquifer live) {
        admitted = new SkyforgeClusterAquifer();
        admitted.water.addAll(live.water);
        admitted.head.addAll(live.head);
    }

    // Provider runs are separated by rock. A failed head cell vetoes the entire run below.
    static SkyforgeClusterAquifer replay(SkyforgeClusterAquifer input, Map<BlockPos, String> failures,
                                         Map<BlockPos, String> reasons) {
        var accepted = new SkyforgeClusterAquifer();
        for (var base : input.water) {
            if (input.water.contains(base.below())) continue;
            String reason = null;
            for (var p = base; input.water.contains(p) || input.head.contains(p); p = p.above()) {
                if (failures.containsKey(p)) {
                    reason = (input.water.contains(p) ? "Water" : "Head") + failures.get(p);
                    break;
                }
            }
            for (var p = base; input.water.contains(p) || input.head.contains(p); p = p.above()) {
                if (reason != null) reasons.put(p, reason);
                else if (input.water.contains(p)) accepted.water.add(p);
                else accepted.head.add(p);
            }
        }
        return accepted;
    }

    private void explain(Map<String, Long> report, SkyforgeClusterAquifer actual) {
        var reasons = new HashMap<BlockPos, String>();
        var replayed = replay(raw, rejected, reasons);
        if (!replayed.water.equals(admitted.water) || !replayed.head.equals(admitted.head))
            throw new IllegalStateException("Run veto replay differs from live candidates");
        report.put("vetoRuns", (long) rejected.size());
        for (var p : sealed.water) if (!actual.water.contains(p))
            report.merge("vetoExtraWater_" + reasons.getOrDefault(p, "Component"), 1L, Long::sum);
        for (var p : sealed.head) if (!actual.head.contains(p))
            report.merge("vetoExtraHead_" + reasons.getOrDefault(p, "Component"), 1L, Long::sum);
        replayed.seal(dry);
        measure(report, "vetoReplayWater", replayed.water, actual.water);
        measure(report, "vetoReplayHead", replayed.head, actual.head);
    }

    void shapedColumn(int x, int z, int bottom, int top, boolean inside) {
        if (interior == null) interior = new SkyforgeClusterAquiferForecast();
        column(x, z, bottom, top);
        if (inside) interior.column(x, z, bottom, top);
    }

    void compareShell(Set<Long> keys, String label) {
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
        String prefix = label.equals("member7") ? "shadow" : label + "Forecast";
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(prefix + "Columns", columns.size(),
                prefix + "InteriorColumns", interior.columns.size(), prefix + "MissingColumns", missing,
                prefix + "ExtraColumns", columns.size() - actual.size() + missing,
                prefix + "BottomErrors", bottom, prefix + "TopErrors", top));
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

    void compare(String label, SkyforgeClusterAquifer actual, Set<BlockPos> air) {
        var report = new TreeMap<String, Long>();
        if (!label.equals("member7")) {
            String prefix = label + "Forecast";
            measure(report, prefix + "Water", mantle.water, actual.water);
            measure(report, prefix + "Head", mantle.head, actual.head);
            measure(report, prefix + "Dry", dry, air);
            measure(report, prefix + "Raw", raw.water, actual.water);
            SkyforgeAutomatedAcceptanceHarness.record(report);
            return;
        }
        explain(report, actual);
        trial.compare(actual.water);
        report.put("mantlePlanNanos", mantleNanos);
        measure(report, "mantleWater", mantle.water, actual.water);
        measure(report, "mantleHead", mantle.head, actual.head);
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
