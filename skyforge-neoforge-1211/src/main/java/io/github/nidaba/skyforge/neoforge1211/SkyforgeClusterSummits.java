package io.github.nidaba.skyforge.neoforge1211;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.IntBinaryOperator;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.RandomState;

/** Development-only matched landscapes. All offsets are integral chunks. */
final class SkyforgeClusterSummits {
    static final int SPACING = 512;
    static final int WATER = 236;
    static boolean enabled() { return Boolean.getBoolean("skyforge.dev.summitScale"); }

    static SkyforgeIslandRelief.Landscape landscape(int ordinal) {
        return switch (ordinal) {
            case 0 -> SkyforgeIslandRelief.Landscape.PLAIN;
            case 1 -> SkyforgeIslandRelief.Landscape.VALLEY;
            case 2 -> SkyforgeIslandRelief.Landscape.HILLS;
            case 3 -> SkyforgeIslandRelief.Landscape.HIGHLANDS;
            case 4 -> SkyforgeIslandRelief.Landscape.ALPINE;
            default -> throw new IllegalArgumentException("Unknown comparison island " + ordinal);
        };
    }

    record Site(int x, int z, int height) {}
    record Selection(Site summit, Site plain) {
        ChunkPos source(ChunkPos target, int ordinal) {
            // The river control is the previously reviewed Spine reach.
            var site = ordinal == 0 ? plain : ordinal == 1 ? new Site(1184, 0, 0) : summit;
            return new ChunkPos(target.x + (site.x - ordinal * SPACING) / 16, target.z + site.z / 16);
        }
    }

    private static final Map<RandomState, Selection> CACHE = new WeakHashMap<>();
    static synchronized Selection select(RandomState state, int water, IntBinaryOperator sample) {
        return CACHE.computeIfAbsent(state, ignored -> search(water, sample));
    }

    // A high point must stand above its surroundings in several directions.
    // A high plateau or a single mountainside should lose to a distinct summit.
    static Selection search(int water, IntBinaryOperator sample) {
        int n = 41, stride = 48;
        int[][] h = new int[n][n];
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++)
            h[i][j] = sample.applyAsInt((i - n / 2) * stride, (j - n / 2) * stride);
        Site peak = null, plain = null;
        int best = Integer.MIN_VALUE, flat = Integer.MAX_VALUE;
        for (int i = 2; i < n - 2; i++) for (int j = 2; j < n - 2; j++) {
            int y = h[i][j], low = y, high = y, maxNeighbor = Integer.MIN_VALUE, total = 0;
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                int v = h[i + dx][j + dz];
                low = Math.min(v, low);
                high = Math.max(v, high);
                if (Math.max(Math.abs(dx), Math.abs(dz)) == 1) {
                    maxNeighbor = Math.max(maxNeighbor, v);
                    total += y - v;
                }
            }
            var site = new Site((i - n / 2) * stride, (j - n / 2) * stride, y);
            int cost = high - low + Math.abs(y - water - 12) / 2 + Math.max(0, water - low) * 4;
            if (y >= water + 2 && cost < flat) { flat = cost; plain = site; }
            int score = total + 6 * (y - maxNeighbor) - 3 * Math.abs(y - water - 100);
            if (y > water + 40 && y >= maxNeighbor && score > best) { best = score; peak = site; }
        }
        if (peak == null || plain == null) throw new IllegalStateException("No summit or plain in survey");
        Site center = peak;
        for (int dx = -32; dx <= 32; dx += 16) for (int dz = -32; dz <= 32; dz += 16) {
            int x = center.x + dx, z = center.z + dz;
            int y = sample.applyAsInt(x, z);
            if (y > peak.height) peak = new Site(x, z, y);
        }
        var selected = new Selection(peak, plain);
        System.getLogger(SkyforgeClusterSummits.class.getName()).log(System.Logger.Level.INFO,
                "SF-IMP-1526 landscape selection " + selected);
        if (SkyforgeAutomatedAcceptanceHarness.serverMode())
            SkyforgeAutomatedAcceptanceHarness.record(Map.of("scaleSummit", peak.toString(),
                    "scalePlain", plain.toString(), "scaleSurveySamples", n * n + 25));
        return selected;
    }

    // Identical linear upland scale on all three copies. Preserve native water and banks.
    static int profile(int rise, int summitRise) {
        if (rise <= 8) return rise;
        return 8 + (int) Math.round((rise - 8) * Math.min(1.0, 64.0 / Math.max(1, summitRise - 8)));
    }
}
