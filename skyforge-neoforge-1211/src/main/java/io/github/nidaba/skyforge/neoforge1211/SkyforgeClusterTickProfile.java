package io.github.nidaba.skyforge.neoforge1211;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Server acceptance only. Keep timing and aggregation out of the worker. */
final class SkyforgeClusterTickProfile {
    private final List<Long> active = new ArrayList<>();
    private final List<Long> intervals = new ArrayList<>();
    private final List<Long> concurrent = new ArrayList<>();
    private final Map<String, Long> peaks = new HashMap<>();
    private long previous;
    private String largestStep = "Other";
    private long largestCost;
    private long worst;
    private String worstStep;
    private long worstCost;
    private boolean done;
    private SkyforgeClusterWaterForecast forecast;

    void track(SkyforgeClusterWaterForecast worker) { forecast = worker; }

    void step(String name, long begin) {
        long cost = System.nanoTime() - begin;
        peaks.merge(name, cost, Math::max);
        if (cost > largestCost) {
            largestStep = name;
            largestCost = cost;
        }
    }

    void subtotal(String name, long begin) {
        peaks.merge(name, System.nanoTime() - begin, Math::max);
    }

    void finish() { done = true; }

    boolean sample(long begin, long end) {
        if (previous != 0) intervals.add(begin - previous);
        previous = begin;
        long duration = end - begin;
        active.add(duration);
        if (forecast != null && forecast.overlaps(begin, end)) concurrent.add(duration);
        if (duration > worst) {
            worst = duration;
            worstStep = largestStep;
            worstCost = largestCost;
        }
        largestStep = "Other";
        largestCost = 0;
        if (!done) return false;
        var result = new HashMap<String, Object>();
        summarize(result, "tickActive", active);
        summarize(result, "tickInterval", intervals);
        summarize(result, "tickConcurrent", concurrent);
        peaks.forEach((name, nanos) -> result.put("tickPeak" + name + "Us", nanos / 1000));
        result.put("tickWorstStep", worstStep);
        result.put("tickWorstStepUs", worstCost / 1000);
        SkyforgeAutomatedAcceptanceHarness.record(result);
        return true;
    }

    static void summarize(Map<String, Object> result, String name, List<Long> samples) {
        if (samples.isEmpty()) throw new IllegalStateException("No samples for " + name);
        samples.sort(null);
        result.put(name + "Count", samples.size());
        for (int percentile : new int[]{50, 95, 99, 100}) {
            int index = (samples.size() * percentile - 1) / 100;
            result.put(name + "P" + percentile + "Us", samples.get(index) / 1000);
        }
        for (int ms : new int[]{50, 100, 250, 1000})
            result.put(name + "Over" + ms, samples.stream().filter(n -> n > ms * 1_000_000L).count());
    }
}
