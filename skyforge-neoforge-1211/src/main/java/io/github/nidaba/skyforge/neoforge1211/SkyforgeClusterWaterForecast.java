package io.github.nidaba.skyforge.neoforge1211;

import io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

/** Acceptance only. Predict wet beds from raw provider samples before destination arrival. */
final class SkyforgeClusterWaterForecast {
    interface Edge { double distance(int x, int z); }
    private final Map<Long, Integer> floors = new HashMap<>();
    private final int datum;
    private SkyforgeClusterAquiferForecast shadow;
    private SkyforgeClusterWaterTrial trial;

    SkyforgeClusterWaterTrial trial() { return trial; }

    SkyforgeClusterAquiferForecast takeShadow() {
        var result = shadow;
        shadow = null;
        return result;
    }
    private final SkyIslandWorldVolumeId owner;
    private final NoiseBasedChunkGenerator provider;
    private final RandomState state;
    private final ChunkPos offset;
    private final java.util.function.Supplier<Edge> footprint;
    private final SkyforgeNeoForge1211ChunkAdapter adapter;
    private final MinecraftNativeSurfaceSnapshot.SourceInputs inputs;
    private final java.util.concurrent.CompletableFuture<Void> finished = new java.util.concurrent.CompletableFuture<>();
    private volatile boolean cancelled;
    private int checks;
    private long maxServerNanos;
    private volatile long completedNanos;

    boolean overlaps(long begin, long end) {
        long completion = completedNanos;
        return end > start && (completion == 0 || begin < completion);
    }
    private boolean reported;
    private final java.util.Iterator<Long> remaining;
    private final Map<Long, MinecraftNativeSurfaceSnapshot> prepared = new java.util.concurrent.ConcurrentHashMap<>();
    private final long start = System.nanoTime();
    private int sampled, unknown, rawWet, generated, steps;
    private long generationNanos, maxStepNanos;

    private final SkyforgeIslandRelief relief;
    private final int summitRise, ceiling;

    SkyforgeClusterWaterForecast(ServerLevel level, io.github.nidaba.skyforge.world.SkyIslandWorldVolume volume,
                                 Set<Long> keys) {
        owner = volume.id();
        int ordinal = owner.groupOrdinal();
        shadow = Boolean.parseBoolean(System.getenv("SF_AQUIFER_FORECAST"))
                ? new SkyforgeClusterAquiferForecast() : null;
        datum = SkyforgeClusterSummits.water(ordinal);
        var generator = (SkyforgeNoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
        provider = generator.terrainProviderGenerator();
        state = generator.terrainProviderRandomState(level.getSeed(), level.registryAccess());
        var selection = SkyforgeClusterSummits.existingSelection(state);
        offset = selection.source(new ChunkPos(0, 0), ordinal);
        adapter = SkyforgeNeoForge1211SurfaceStage.activeAdapter();
        summitRise = selection.site(ordinal).height() - (provider.getSeaLevel() - 1);
        var descriptor = volume.compiledVolume().descriptor();
        relief = shadow == null ? null : SkyforgeClusterSummits.landscape(ordinal)
                .policy(datum, descriptor.nominalRadius(), descriptor.undersideDepth());
        ceiling = shadow == null ? 0 : Math.min(level.getMaxBuildHeight() - 1,
                (int) Math.floor(adapter.volumeBounds(owner).orElseThrow().maximumY())
                        + MinecraftNativeSurfaceTopAdapter.MAX_PROVIDER_SURFACE_RISE_BLOCKS);
        footprint = SkyforgeNeoForge1211SurfaceStage.waterEdge(owner, new ChunkPos(keys.iterator().next()));
        inputs = MinecraftNativeSurfaceSnapshot.SourceInputs.capture(level, level.structureManager());
        remaining = Set.copyOf(keys).iterator();
    }

    void cancel() { cancelled = true; }

    private void prepare() {
        boolean comparison = owner.groupOrdinal() != 7;
        var edge = footprint.get();
        while (remaining.hasNext()) {
            if (cancelled) return;
            long step = System.nanoTime();
            steps++;
            var chunk = new ChunkPos(remaining.next());
            var source = new ChunkPos(chunk.x + offset.x, chunk.z + offset.z);
            MinecraftNativeSurfaceSnapshot tile = null;
            for (int i = 0; i < 256; i++) {
                int x = chunk.getMinBlockX() + (i & 15);
                int z = chunk.getMinBlockZ() + (i >> 4);
                double distance = edge.distance(x, z);
                // Inside the dry collar the authored cap has zero weight.
                // The summit policies preserve all elevations below the datum.
                boolean interior = distance > 12;
                if (!interior && (shadow == null || adapter.integerSolidRange(owner, x, z).isEmpty())) continue;
                if (tile == null) {
                    long before = System.nanoTime();
                    if (comparison)
                        tile = MinecraftNativeSurfaceSnapshot.priorSurface(inputs, provider, state, source);
                    if (tile == null) {
                        tile = MinecraftNativeSurfaceSnapshot.forecastSurface(inputs, provider, state, source);
                        generated++;
                    }
                    generationNanos += System.nanoTime() - before;
                    if (!comparison && prepared.putIfAbsent(source.toLong(), tile) != null)
                        throw new IllegalStateException("Duplicate prepared tile " + source);
                }
                var surface = tile.surface(i & 15, i >> 4);
                if (surface.isEmpty()) {
                    if (interior) unknown++;
                    continue;
                }
                int bed = surface.get().worldY();
                int depth = tile.waterDepth(i & 15, i >> 4);
                int translated = bed + datum - (provider.getSeaLevel() - 1);
                if (shadow != null) {
                    var range = adapter.integerSolidRange(owner, x, z).orElseThrow();
                    int bottom = Math.max(range.minimumY(), inputs.height().getMinBuildHeight());
                    int profile = SkyforgeClusterLandscape.summitProfile(owner.groupOrdinal(), translated, datum, summitRise);
                    int top = SkyforgeClusterLandscape.surface(range.maximumY(), profile, datum, distance, bottom, ceiling);
                    top = SkyforgeClusterLandscape.shore(top, datum, depth, distance, ceiling);
                    shadow.shapedColumn(x, z, bottom, relief.adapt(top, distance, bottom + 5), interior);
                }
                if (comparison || !interior) continue;
                sampled++;
                if (depth <= 0) continue;
                rawWet++;
                var range = adapter.integerSolidRange(owner, x, z).orElseThrow();
                int floor = projectedBed(datum, translated, depth, distance, range.minimumY());
                if (floor < datum) floors.put(BlockPos.asLong(x, 0, z), floor);
            }
            if (shadow != null && tile != null) shadow.tile(chunk, tile.caveSample);
            maxStepNanos = Math.max(maxStepNanos, System.nanoTime() - step);
        }
        if (!comparison && floors.isEmpty()) throw new IllegalStateException("Empty pre-arrival water forecast");
        if (!cancelled && shadow != null) {
            shadow.finish(datum - (provider.getSeaLevel() - 1));
            shadow.predictMantle(p -> SkyforgeMinecraftBlockPalette.DIRT.equals(
                    adapter.originalTerrainBlockKey(owner, p.getX(), p.getY(), p.getZ())));
            if (!comparison) trial = shadow.startTrial();
        }
    }

    // One worker per staged massif. Never wait for provider futures on the tick thread.
    boolean advance() {
        if (reported) return true;
        long before = System.nanoTime();
        if (++checks == 1) {
            Thread.ofVirtual().name("skyforge-water-forecast").start(() -> {
                try {
                    prepare();
                    completedNanos = System.nanoTime();
                    finished.complete(null);
                } catch (Throwable failure) {
                    finished.completeExceptionally(failure);
                }
            });
            maxServerNanos = System.nanoTime() - start;
            return false;
        }
        boolean ready = finished.isDone();
        maxServerNanos = Math.max(maxServerNanos, System.nanoTime() - before);
        if (!ready) return false;
        finished.join();
        if (cancelled) throw new IllegalStateException("Cancelled forecast cannot be published");
        if (owner.groupOrdinal() != 7) {
            String key = "member" + owner.groupOrdinal() + "Forecast";
            SkyforgeAutomatedAcceptanceHarness.record(Map.of(key + "Generated", generated,
                    key + "Us", (completedNanos - start) / 1000));
            reported = true;
            return true;
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("forecastServerChecks", checks,
                "forecastMaxServerUs", maxServerNanos / 1000));
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("forecastSteps", steps, "forecastSampled", sampled,
                "forecastMaxStepUs", maxStepNanos / 1000,
                "forecastGenerated", generated, "forecastGenerationUs", generationNanos / 1000,
                "forecastUnknown", unknown, "forecastRawWet", rawWet, "forecastColumns", floors.size(),
                "forecastUs", (completedNanos - start) / 1000));
        reported = true;
        return true;
    }

    void recordLead(long demand) {
        if (!reported || demand < start) throw new IllegalStateException("Invalid forecast timing");
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(
                "forecastLeadUs", (demand - start) / 1000,
                "forecastOverlapUs", (Math.min(demand, completedNanos) - start) / 1000,
                "forecastRemainingUs", Math.max(0L, completedNanos - demand) / 1000,
                "forecastSpareUs", Math.max(0L, demand - completedNanos) / 1000,
                "forecastGateUs", (System.nanoTime() - demand) / 1000));
    }

    MinecraftNativeSurfaceSnapshot take(SkyIslandWorldVolumeId target, NoiseBasedChunkGenerator generator,
            RandomState random, ChunkPos source) {
        if (!owner.equals(target) || provider != generator || state != random) return null;
        return prepared.remove(source.toLong());
    }

    static int projectedBed(int datum, int translated, int depth, double distance, int bottom) {
        int top = SkyforgeClusterLandscape.surface(datum, translated, datum, distance, bottom, Integer.MAX_VALUE);
        return SkyforgeClusterLandscape.retainShore(top, datum, depth, Integer.MAX_VALUE);
    }

    void compare(SkyforgeClusterWaterSurvey.Choice actual, SkyforgeClusterWaterSurvey survey) {
        if (!prepared.isEmpty()) throw new IllegalStateException("Unused forecast tiles " + prepared.size());
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("forecastReused", generated - prepared.size()));
        if (datum != actual.y()) throw new IllegalStateException("Forecast datum changed");
        int exact = 0, wrongFloor = 0, missed = 0, rejected = 0;
        for (var fill : actual.columns()) {
            long key = BlockPos.asLong(fill.x(), 0, fill.z());
            var floor = floors.remove(key);
            if (floor == null) missed++;
            else if (floor != fill.floor()) wrongFloor++;
            else exact++;
        }
        for (var entry : floors.entrySet()) {
            var p = BlockPos.of(entry.getKey());
            if (survey.top(p.getX(), p.getZ()) == entry.getValue()) rejected++;
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("forecastExact", exact, "forecastMissed", missed,
                "forecastWrongFloor", wrongFloor, "forecastExtra", floors.size(), "forecastMatchingBedExcluded", rejected));
    }
}
