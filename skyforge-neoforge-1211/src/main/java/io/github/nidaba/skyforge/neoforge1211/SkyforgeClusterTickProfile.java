package io.github.nidaba.skyforge.neoforge1211;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Server acceptance only. Keep timing and aggregation out of the worker. */
final class SkyforgeClusterTickProfile {
    // Only the connected test opts in. Observe the server thread, never game objects.
    private final StallProbe probe = Boolean.parseBoolean(System.getenv("SF_STALL_PROBE"))
            ? new StallProbe(Thread.currentThread()) : null;

    private static final class StallProbe {
        private record Window(int ordinal, long start) {}
        private volatile Window active;
        private final Thread worker;
        private final java.util.concurrent.ConcurrentLinkedQueue<String> samples =
                new java.util.concurrent.ConcurrentLinkedQueue<>();

        StallProbe(Thread server) {
            worker = Thread.ofPlatform().daemon().name("skyforge-acceptance-stalls").start(() -> {
                try {
                    int count = 0;
                    while (server.isAlive() && count < 128) {
                        Thread.sleep(25);
                        var window = active;
                        if (window == null) continue;
                        long ms = (System.nanoTime() - window.start()) / 1_000_000;
                        if (ms < 100) continue;
                        var state = server.getState();
                        var trace = server.getStackTrace();
                        if (active != window) continue;
                        var frames = new StringBuilder();
                        for (int i = 0; i < Math.min(18, trace.length); i++) {
                            var frame = trace[i];
                            String name = frame.getClassName();
                            frames.append(' ').append(name.substring(name.lastIndexOf('.') + 1))
                                    .append('.').append(frame.getMethodName()).append('@').append(frame.getLineNumber());
                        }
                        samples.add(window.ordinal() + " " + ms + "ms " + state + frames);
                        count++;
                    }
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
            });
        }
    }

    void openTick(long start) {
        if (probe != null) probe.active = new StallProbe.Window(exploration.size() + 1, start);
    }

    void closeTick() {
        if (probe != null) probe.active = null;
    }

    void stopProbe() {
        closeTick();
        if (probe != null) probe.worker.interrupt();
    }
    private final List<Long> active = new ArrayList<>();
    private final List<Long> exploration = new ArrayList<>();
    private final List<Long> approach = new ArrayList<>();
    private final Map<String, Long> totals = new HashMap<>();
    private boolean approaching;
    private long auditBegin;
    final Map<Integer, SkyforgeClusterSurfaceReads.Scan> scans = new HashMap<>();
    private long exploreMax, exploreCost, beforeAuditCost;
    private String exploreStep, beforeAuditStep;
    private int populated, batches, maxBatch;
    final boolean adaptive = Boolean.parseBoolean(System.getenv().getOrDefault("SF_ADAPTIVE_POPULATION", "false"));

    // One complete origin is the smallest safe unit. Always make progress
    // even when other server work has already exhausted this tick's target.
    static boolean yieldPopulation(int completed, long elapsed) {
        return completed >= 6 || (completed > 0 && elapsed >= 30_000_000L);
    }

    void population(int count) {
        if (count == 0) return;
        populated += count;
        batches++;
        maxBatch = Math.max(maxBatch, count);
    }

    void approachTick() { approaching = true; }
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
        totals.merge(name, cost, Long::sum);
        if (name.equals("ReturnAudit")) {
            auditBegin = begin;
            beforeAuditCost = largestCost;
            beforeAuditStep = largestStep;
        }
        if (cost > largestCost) {
            largestStep = name;
            largestCost = cost;
        }
    }

    void subtotal(String name, long begin) {
        long cost = System.nanoTime() - begin;
        peaks.merge(name, cost, Math::max);
        totals.merge(name, cost, Long::sum);
    }

    void finish() { done = true; }

    // Collector counters are JVM-wide, with millisecond precision. Their delta
    // provides context only and must not be subtracted from thread CPU or wall time.
    static final class Timing {
        private final java.lang.management.ThreadMXBean thread = java.lang.management.ManagementFactory.getThreadMXBean();
        private final List<java.lang.management.GarbageCollectorMXBean> collectors =
                java.lang.management.ManagementFactory.getGarbageCollectorMXBeans();
        private long start, post;
        private long firstWater, lastWater;
        private int waterTicks;

        void waterTick() {
            if (post != 0) return;
            lastWater = System.nanoTime();
            if (++waterTicks == 1) firstWater = lastWater;
        }
        private Counters first, cutoff;

        private Counters read() {
            long cpu = thread.isCurrentThreadCpuTimeSupported() && thread.isThreadCpuTimeEnabled()
                    ? thread.getCurrentThreadCpuTime() : -1;
            long count = 0, millis = 0;
            for (var collector : collectors) {
                long n = collector.getCollectionCount(), time = collector.getCollectionTime();
                if (n < 0 || time < 0) return new Counters(cpu, -1, -1);
                count += n;
                millis += time;
            }
            return new Counters(cpu, count, millis);
        }

        void begin(long now) {
            start = now;
            post = 0;
            waterTicks = 0;
            firstWater = lastWater = 0;
            first = read();
            cutoff = null;
        }
        void enterPost() { post = System.nanoTime(); }
        void beforeAudit() { cutoff = read(); }
        Tick finish(int ordinal, long elapsed, String step, long cost) {
            var last = cutoff == null ? read() : cutoff;
            return new Tick(ordinal, elapsed, post == 0 ? -1 : post - start,
                    delta(first.cpu(), last.cpu()), delta(first.collections(), last.collections()),
                    delta(first.millis(), last.millis()), step, cost, waterTicks, lastWater - firstWater);
        }
    }

    private record Counters(long cpu, long collections, long millis) {}

    static long delta(long from, long to) {
        return from < 0 || to < from ? -1 : to - from;
    }

    record Tick(int ordinal, long elapsed, long prePost, long cpu, long collections, long millis,
                String step, long cost, int waterTicks, long waterSpan) {
        void record(Map<String, Object> out, String prefix) {
            out.put(prefix + "Ordinal", ordinal);
            out.put(prefix + "WallUs", elapsed / 1000);
            out.put(prefix + "BeforeHandlerUs", prePost < 0 ? -1 : prePost / 1000);
            out.put(prefix + "CpuUs", cpu < 0 ? -1 : cpu / 1000);
            out.put(prefix + "NonCpuUs", cpu < 0 ? -1 : Math.max(0, elapsed - cpu) / 1000);
            out.put(prefix + "GcCount", collections);
            out.put(prefix + "GcMillis", millis);
            out.put(prefix + "Step", step);
            out.put(prefix + "StepUs", cost / 1000);
            out.put(prefix + "WaterTicks", waterTicks);
            out.put(prefix + "WaterSpanUs", waterSpan / 1000);
        }
    }

    private final List<Tick> slow = new ArrayList<>();
    private Tick busiestWater;
    private int caveCommitOrdinal;
    private int sourceWindowTicks, sourceWindowPeak, sourceWindowTotal;

    boolean sample(long begin, long end, Timing timing) {
        closeTick();
        if (previous != 0) intervals.add(begin - previous);
        previous = begin;
        long duration = end - begin;
        active.add(duration);
        // Retain the original whole-tick distribution. End the exploration
        // measurement at the start of the harness-only return inspection.
        long elapsed = (auditBegin == 0 ? end : auditBegin) - begin;
        exploration.add(elapsed);
        if (peaks.containsKey("member7Commit") && caveCommitOrdinal == 0) caveCommitOrdinal = exploration.size();
        int sinceCommit = exploration.size() - caveCommitOrdinal;
        if (caveCommitOrdinal > 0 && sinceCommit >= 5 && sinceCommit <= 20) {
            sourceWindowTicks++;
            sourceWindowPeak = Math.max(sourceWindowPeak, timing.waterTicks);
            sourceWindowTotal += timing.waterTicks;
        }
        if (timing.waterTicks > 0 && (busiestWater == null || timing.waterTicks > busiestWater.waterTicks()))
            busiestWater = timing.finish(exploration.size(), elapsed, auditBegin == 0 ? largestStep : beforeAuditStep,
                    auditBegin == 0 ? largestCost : beforeAuditCost);
        if (slow.size() < 5 || elapsed > slow.getLast().elapsed()) {
            slow.add(timing.finish(exploration.size(), elapsed, auditBegin == 0 ? largestStep : beforeAuditStep,
                    auditBegin == 0 ? largestCost : beforeAuditCost));
            slow.sort(java.util.Comparator.comparingLong(Tick::elapsed).reversed());
            if (slow.size() > 5) slow.removeLast();
        }
        if (elapsed > exploreMax) {
            exploreMax = elapsed;
            exploreCost = auditBegin == 0 ? largestCost : beforeAuditCost;
            exploreStep = auditBegin == 0 ? largestStep : beforeAuditStep;
        }
        if (approaching) approach.add(duration);
        approaching = false;
        auditBegin = 0;
        if (forecast != null && forecast.overlaps(begin, end)) concurrent.add(duration);
        if (duration > worst) {
            worst = duration;
            worstStep = largestStep;
            worstCost = largestCost;
        }
        largestStep = "Other";
        largestCost = 0;
        if (!done) return false;
        stopProbe();
        var result = new HashMap<String, Object>();
        if (probe != null) {
            int count = 0;
            for (String trace : probe.samples) result.put("stallTrace" + ++count, trace);
            result.put("stallTraceCount", count);
        }
        result.put("tickCaveCommitOrdinal", caveCommitOrdinal);
        result.put("tickSourceWindowTicks", sourceWindowTicks);
        result.put("tickSourceWindowPeak", sourceWindowPeak);
        result.put("tickSourceWindowTotal", sourceWindowTotal);
        if (busiestWater != null) busiestWater.record(result, "tickBusiest");
        for (int i = 0; i < slow.size(); i++) slow.get(i).record(result, "tickSlow" + (i + 1));
        summarize(result, "tickActive", active);
        summarize(result, "tickExplore", exploration);
        summarize(result, "tickApproach", approach);
        result.put("populationAdaptive", adaptive);
        result.put("populationProcessed", populated);
        result.put("populationBatches", batches);
        result.put("populationLargest", maxBatch);
        totals.forEach((name, nanos) -> result.put("tickTotal" + name + "Us", nanos / 1000));
        summarize(result, "tickInterval", intervals);
        summarize(result, "tickConcurrent", concurrent);
        peaks.forEach((name, nanos) -> result.put("tickPeak" + name + "Us", nanos / 1000));
        result.put("tickWorstStep", worstStep);
        result.put("tickExploreWorstStep", exploreStep);
        result.put("tickExploreWorstStepUs", exploreCost / 1000);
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
