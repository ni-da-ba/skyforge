package io.github.nidaba.skyforge.neoforge1211;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.level.ChunkPos;

/** Matched pre-decoration columns for the fresh cluster acceptance only. */
final class SkyforgeSurfaceComparison {
    private final int[] authored = new int[256];
    private final int[] legacy = new int[256];
    private final int[] composed = new int[256];
    final int[] formed = new int[256];
    final boolean[] rimContact = new boolean[256];
    final boolean[] interior = new boolean[256];
    final int[] translated = new int[256];
    final int[] profile = new int[256];
    private final int[] unconstrained = new int[256];
    private final double[] clearance = new double[256];

    double clearance(int i) { return clearance[i]; }

    void beforeRelief(int i, int y, double distance) {
        unconstrained[i] = y;
        clearance[i] = distance;
    }
    private final boolean[] present = new boolean[256];
    final SkyforgeWaterOverlap.Source[] sources = new SkyforgeWaterOverlap.Source[256];

    void trace(int i, MinecraftNativeSurfaceSnapshot snapshot, boolean rim, boolean projectedDirt) {
        var nativeTop = snapshot.surface(i & 15, i >> 4).orElseThrow();
        sources[i] = new SkyforgeWaterOverlap.Source(snapshot.originalDepth(i), snapshot.waterBiome(i),
                snapshot.waterDepth(i & 15, i >> 4), nativeTop.worldY(), composed[i], formed[i],
                SkyforgeMinecraftBlockPalette.DIRT.equals(nativeTop.blockKey()), rim, projectedDirt);
    }

    void record(int i, int original, int oldTop, int newTop) {
        authored[i] = original;
        legacy[i] = oldTop;
        composed[i] = newTop;
        present[i] = true;
    }

    static Map<String, Integer> evidence(String label, Map<Long, SkyforgeClusterGround> chunks) {
        Map<String, Integer> result = new HashMap<>();
        String[] stages = {"Authored", "Legacy", "Composed", "Formed"};
        for (int stage = 0; stage < stages.length; stage++) {
            int samples = 0, pits = 0, grooves = 0, peaks = 0;
            for (var entry : chunks.entrySet()) {
                var tile = entry.getValue().comparison;
                if (tile == null) continue;
                int x0 = ChunkPos.getX(entry.getKey()) * 16;
                int z0 = ChunkPos.getZ(entry.getKey()) * 16;
                for (int i = 0; i < 256; i++) {
                    if (!tile.present[i]) continue;
                    int x = x0 + (i & 15), z = z0 + (i >> 4);
                    int y = tile.height(stage, i);
                    int a = at(chunks, stage, x - 1, z), b = at(chunks, stage, x + 1, z);
                    int c = at(chunks, stage, x, z - 1), d = at(chunks, stage, x, z + 1);
                    if (Math.min(Math.min(a, b), Math.min(c, d)) == Integer.MIN_VALUE) continue;
                    samples++;
                    if (a > y && b > y && c > y && d > y) pits++;
                    if ((a > y && b > y) || (c > y && d > y)) grooves++;
                    if ((a < y && b < y) || (c < y && d < y)) peaks++;
                }
            }
            String prefix = label + stages[stage];
            result.put(prefix + "Samples", samples);
            result.put(prefix + "Pits", pits);
            result.put(prefix + "Grooves", grooves);
            result.put(prefix + "Peaks", peaks);
        }
        if (SkyforgeClusterSummits.enabled() && label.startsWith("member"))
            compareRim(label.equals("member1") ? "valley" : label, chunks, result,
                    SkyforgeClusterSummits.water(Integer.parseInt(label.substring(6))));
        return result;
    }

    // Compare the exact same adjacent pairs, including cross-chunk pairs, excluding
    // air outside the island. Count steep changes in the first 32 blocks of land.
    private static void compareRim(String prefix, Map<Long, SkyforgeClusterGround> chunks, Map<String, Integer> result,
            int water) {
        int before = 0, after = 0, maxBefore = 0, maxAfter = 0, protectedChanges = 0;
        for (var entry : chunks.entrySet()) {
            var tile = entry.getValue().comparison;
            if (tile == null) continue;
            for (int i = 0; i < 256; i++) {
                if (!tile.present[i] || tile.clearance[i] <= 0) continue;
                int x = ChunkPos.getX(entry.getKey()) * 16 + (i & 15);
                int z = ChunkPos.getZ(entry.getKey()) * 16 + (i >> 4);
                if (tile.unconstrained[i] <= water + 8
                        && tile.formed[i] != tile.unconstrained[i]) protectedChanges++;
                if (!SkyforgeClusterSummits.hub() && x == 600 && z == 30) {
                    result.put("valleyOldPeakClearance", (int) Math.round(tile.clearance[i]));
                    result.put("valleyOldPeakBefore", tile.unconstrained[i]);
                    result.put("valleyOldPeakAfter", tile.formed[i]);
                }
                for (int axis = 0; axis < 2; axis++) {
                    int nx = x + axis, nz = z + 1 - axis;
                    var neighbor = chunks.get(ChunkPos.asLong(nx >> 4, nz >> 4));
                    if (neighbor == null || neighbor.comparison == null) continue;
                    var other = neighbor.comparison;
                    int j = (nx & 15) + 16 * (nz & 15);
                    if (!other.present[j] || other.clearance[j] <= 0
                            || Math.min(tile.clearance[i], other.clearance[j]) > 32) continue;
                    int a = Math.abs(tile.unconstrained[i] - other.unconstrained[j]);
                    int b = Math.abs(tile.formed[i] - other.formed[j]);
                    if (a >= 5) before++;
                    if (b >= 5) after++;
                    maxBefore = Math.max(maxBefore, a);
                    maxAfter = Math.max(maxAfter, b);
                }
            }
        }
        result.put(prefix + "SteepBefore", before);
        result.put(prefix + "SteepAfter", after);
        result.put(prefix + "MaxBefore", maxBefore);
        result.put(prefix + "MaxAfter", maxAfter);
        result.put(prefix + "ProtectedChanges", protectedChanges);
    }

    private static int at(Map<Long, SkyforgeClusterGround> chunks, int stage, int x, int z) {
        var ground = chunks.get(ChunkPos.asLong(x >> 4, z >> 4));
        int i = (x & 15) + 16 * (z & 15);
        if (ground == null || ground.comparison == null || !ground.comparison.present[i]) return Integer.MIN_VALUE;
        return ground.comparison.height(stage, i);
    }

    private int height(int stage, int i) {
        return switch (stage) {
            case 0 -> authored[i];
            case 1 -> legacy[i];
            case 2 -> composed[i];
            default -> formed[i];
        };
    }
}
