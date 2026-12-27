package io.github.nidaba.skyforge.neoforge1211;

import io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** Acceptance only. Predict wet beds from raw provider samples before destination arrival. */
final class SkyforgeClusterWaterForecast {
    interface Edge { double distance(int x, int z); }
    private final Map<Long, Integer> floors = new HashMap<>();
    private final Set<Long> probes = new java.util.HashSet<>();
    private final int datum;

    SkyforgeClusterWaterForecast(ServerLevel level, SkyIslandWorldVolumeId owner, Set<Long> keys) {
        long start = System.nanoTime();
        int ordinal = owner.groupOrdinal();
        datum = SkyforgeClusterSummits.water(ordinal);
        var generator = (SkyforgeNoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
        var provider = generator.terrainProviderGenerator();
        var state = generator.terrainProviderRandomState(level.getSeed(), level.registryAccess());
        var selection = SkyforgeClusterSummits.existingSelection(state);
        var edge = SkyforgeNeoForge1211SurfaceStage.waterEdge(owner, new ChunkPos(keys.iterator().next()));
        int sampled = 0, unknown = 0, rawWet = 0, tiles = 0;
        long probeNanos = 0;
        for (long key : keys) {
            var chunk = new ChunkPos(key);
            var source = selection.source(chunk, ordinal);
            var tile = MinecraftNativeSurfaceSnapshot.peekProviderSurface(provider, state,
                    level.getMinBuildHeight(), level.getMaxBuildHeight(), source);
            if (tile != null) tiles++;
            for (int i = 0; i < 256; i++) {
                int x = chunk.getMinBlockX() + (i & 15);
                int z = chunk.getMinBlockZ() + (i >> 4);
                double distance = edge.distance(x, z);
                // Inside the dry collar the authored cap has zero weight.
                // The summit policies preserve all elevations below the datum.
                if (distance <= 12) continue;
                var surface = tile == null ? null : tile.surface(i & 15, i >> 4).orElse(null);
                int bed, depth;
                if (surface == null) {
                    // Raw noise lacks surface rules. Track these predictions independently.
                    long before = System.nanoTime();
                    probes.add(BlockPos.asLong(x, 0, z));
                    var column = provider.getBaseColumn(source.getMinBlockX() + (i & 15),
                            source.getMinBlockZ() + (i >> 4), level, state);
                    bed = MinecraftNativeSurfaceSnapshot.firstSolidSurfaceY(column,
                            level.getMinBuildHeight(), level.getMaxBuildHeight());
                    depth = 0;
                    if (bed != Integer.MIN_VALUE)
                        while (bed + depth + 1 < level.getMaxBuildHeight() && column.getBlock(bed + depth + 1)
                                .is(net.minecraft.world.level.block.Blocks.WATER)) depth++;
                    probeNanos += System.nanoTime() - before;
                    if (bed == Integer.MIN_VALUE) {
                        unknown++;
                        continue;
                    }
                } else {
                    bed = surface.worldY();
                    depth = tile.waterDepth(i & 15, i >> 4);
                }
                sampled++;
                if (depth <= 0) continue;
                rawWet++;
                int translated = bed + datum - (provider.getSeaLevel() - 1);
                var range = SkyforgeNeoForge1211SurfaceStage.integerSolidRange(owner, x, z).orElseThrow();
                int floor = projectedBed(datum, translated, depth, distance, range.minimumY());
                if (floor < datum) floors.put(BlockPos.asLong(x, 0, z), floor);
            }
        }
        if (floors.isEmpty()) throw new IllegalStateException("Empty pre-arrival water forecast");
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("forecastTiles", tiles, "forecastSampled", sampled,
                "forecastProbes", probes.size(), "forecastProbeUs", probeNanos / 1000,
                "forecastUnknown", unknown, "forecastRawWet", rawWet, "forecastColumns", floors.size(),
                "forecastUs", (System.nanoTime() - start) / 1000));
    }

    static int projectedBed(int datum, int translated, int depth, double distance, int bottom) {
        int top = SkyforgeClusterLandscape.surface(datum, translated, datum, distance, bottom, Integer.MAX_VALUE);
        return SkyforgeClusterLandscape.retainShore(top, datum, depth, Integer.MAX_VALUE);
    }

    void compare(SkyforgeClusterWaterSurvey.Choice actual, SkyforgeClusterWaterSurvey survey) {
        if (datum != actual.y()) throw new IllegalStateException("Forecast datum changed");
        int exact = 0, wrongFloor = 0, missed = 0, rejected = 0;
        int probeActual = 0, probeExact = 0;
        for (var fill : actual.columns()) {
            long key = BlockPos.asLong(fill.x(), 0, fill.z());
            boolean probe = probes.contains(key);
            if (probe) probeActual++;
            var floor = floors.remove(key);
            if (floor == null) missed++;
            else if (floor != fill.floor()) wrongFloor++;
            else {
                exact++;
                if (probe) probeExact++;
            }
        }
        for (var entry : floors.entrySet()) {
            var p = BlockPos.of(entry.getKey());
            if (survey.top(p.getX(), p.getZ()) == entry.getValue()) rejected++;
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("forecastExact", exact, "forecastMissed", missed,
                "forecastProbeActual", probeActual, "forecastProbeExact", probeExact,
                "forecastProbeExtra", floors.keySet().stream().filter(probes::contains).count(),
                "forecastWrongFloor", wrongFloor, "forecastExtra", floors.size(), "forecastMatchingBedExcluded", rejected));
    }
}
