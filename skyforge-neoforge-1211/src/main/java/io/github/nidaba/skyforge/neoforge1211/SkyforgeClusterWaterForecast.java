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
    private final SkyIslandWorldVolumeId owner;
    private final NoiseBasedChunkGenerator provider;
    private final RandomState state;
    private final SkyforgeClusterSummits.Selection selection;
    private final Edge edge;
    private final java.util.Iterator<Long> remaining;
    private final Map<Long, MinecraftNativeSurfaceSnapshot> prepared = new java.util.concurrent.ConcurrentHashMap<>();
    private final long start = System.nanoTime();
    private int sampled, unknown, rawWet, generated, steps;
    private long generationNanos, maxStepNanos;

    SkyforgeClusterWaterForecast(ServerLevel level, SkyIslandWorldVolumeId owner, Set<Long> keys) {
        this.owner = owner;
        int ordinal = owner.groupOrdinal();
        datum = SkyforgeClusterSummits.water(ordinal);
        var generator = (SkyforgeNoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
        provider = generator.terrainProviderGenerator();
        state = generator.terrainProviderRandomState(level.getSeed(), level.registryAccess());
        selection = SkyforgeClusterSummits.existingSelection(state);
        edge = SkyforgeNeoForge1211SurfaceStage.waterEdge(owner, new ChunkPos(keys.iterator().next()));
        remaining = Set.copyOf(keys).iterator();
    }

    // Deliberately bypass the western surface cache. One complete detached
    // source per step measures the cost of indivisible work on the server.
    boolean advance(ServerLevel level) {
        long step = steps++ == 0 ? start : System.nanoTime();
        while (remaining.hasNext()) {
            var chunk = new ChunkPos(remaining.next());
            var source = selection.source(chunk, owner.groupOrdinal());
            MinecraftNativeSurfaceSnapshot tile = null;
            for (int i = 0; i < 256; i++) {
                int x = chunk.getMinBlockX() + (i & 15);
                int z = chunk.getMinBlockZ() + (i >> 4);
                double distance = edge.distance(x, z);
                // Inside the dry collar the authored cap has zero weight.
                // The summit policies preserve all elevations below the datum.
                if (distance <= 12) continue;
                if (tile == null) {
                    long before = System.nanoTime();
                    tile = MinecraftNativeSurfaceSnapshot.forecastSurface(level, provider, state, source);
                    generationNanos += System.nanoTime() - before;
                    if (prepared.putIfAbsent(source.toLong(), tile) != null)
                        throw new IllegalStateException("Duplicate prepared tile " + source);
                    generated++;
                }
                var surface = tile.surface(i & 15, i >> 4);
                if (surface.isEmpty()) {
                    unknown++;
                    continue;
                }
                int bed = surface.get().worldY();
                int depth = tile.waterDepth(i & 15, i >> 4);
                sampled++;
                if (depth <= 0) continue;
                rawWet++;
                int translated = bed + datum - (provider.getSeaLevel() - 1);
                var range = SkyforgeNeoForge1211SurfaceStage.integerSolidRange(owner, x, z).orElseThrow();
                int floor = projectedBed(datum, translated, depth, distance, range.minimumY());
                if (floor < datum) floors.put(BlockPos.asLong(x, 0, z), floor);
            }
            if (tile != null) break;
        }
        maxStepNanos = Math.max(maxStepNanos, System.nanoTime() - step);
        if (remaining.hasNext()) return false;
        if (floors.isEmpty()) throw new IllegalStateException("Empty pre-arrival water forecast");
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("forecastSteps", steps, "forecastSampled", sampled,
                "forecastMaxStepUs", maxStepNanos / 1000,
                "forecastGenerated", generated, "forecastGenerationUs", generationNanos / 1000,
                "forecastUnknown", unknown, "forecastRawWet", rawWet, "forecastColumns", floors.size(),
                "forecastUs", (System.nanoTime() - start) / 1000));
        return true;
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
