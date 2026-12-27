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
    static boolean hub() { return enabled() && Boolean.getBoolean("skyforge.dev.naturalCluster"); }

    static int profileOrdinal(int ordinal) {
        return ordinal >= 5 && ordinal <= 7 ? ordinal - 3 : ordinal;
    }

    static int hubRadius(int ordinal) {
        return switch (profileOrdinal(ordinal)) {
            case 0 -> 128;
            case 1 -> 96;
            case 2 -> 64;
            case 3 -> 88;
            case 4 -> 112;
            default -> throw new IllegalArgumentException("Unknown cluster island " + ordinal);
        };
    }

    // A single chunk-aligned translation keeps provider samples continuous
    // across every destination chunk, including negative coordinates.
    static int aligned(double center) { return Math.toIntExact(Math.round(center / 16.0) * 16); }

    static int centerX(int ordinal) {
        return hub() ? aligned(SkyforgeNeoForge1211DevRuntime.catalog().volumes().get(ordinal)
                .compiledVolume().descriptor().centerX()) : ordinal * SPACING;
    }

    static int centerZ(int ordinal) {
        return hub() ? aligned(SkyforgeNeoForge1211DevRuntime.catalog().volumes().get(ordinal)
                .compiledVolume().descriptor().centerZ()) : 0;
    }

    static int water(int ordinal) {
        return hub() ? SkyforgeClusterLandscape.waterY((int) Math.round(SkyforgeNeoForge1211DevRuntime.catalog()
                .volumes().get(ordinal).compiledVolume().descriptor().suspensionElevation())) : WATER;
    }

    static SkyforgeIslandRelief.Landscape landscape(int ordinal) {
        return switch (profileOrdinal(ordinal)) {
            case 0 -> SkyforgeIslandRelief.Landscape.PLAIN;
            case 1 -> SkyforgeIslandRelief.Landscape.VALLEY;
            case 2 -> SkyforgeIslandRelief.Landscape.HILLS;
            case 3 -> SkyforgeIslandRelief.Landscape.HIGHLANDS;
            case 4 -> SkyforgeIslandRelief.Landscape.ALPINE;
            default -> throw new IllegalArgumentException("Unknown comparison island " + ordinal);
        };
    }

    record Site(int x, int z, int height) {}
    static int radius(int ordinal) {
        if (hub()) return hubRadius(ordinal);
        return switch (ordinal) {
            case 0, 1, 3 -> 104;
            case 2 -> 64;
            case 4 -> 160;
            default -> throw new IllegalArgumentException("Unknown comparison island " + ordinal);
        };
    }
    static final int DEPTH = 72;
    private static final int STRIDE = 48;
    private static final Site RIVER = new Site(1184, 0, 0);

    record Selection(Site plain, Site hills, Site highlands, Site alpine) {
        Site site(int ordinal) {
            return switch (landscape(ordinal)) {
                case PLAIN -> plain;
                case VALLEY -> RIVER;
                case HILLS -> hills;
                case HIGHLANDS -> highlands;
                case ALPINE -> alpine;
            };
        }

        ChunkPos source(ChunkPos target, int ordinal) {
            var site = site(ordinal);
            return new ChunkPos(target.x + (site.x - centerX(ordinal)) / 16,
                    target.z + (site.z - centerZ(ordinal)) / 16);
        }
    }

    private static final Map<RandomState, Selection> CACHE = new WeakHashMap<>();
    static synchronized Selection existingSelection(RandomState state) {
        return java.util.Objects.requireNonNull(CACHE.get(state), "Missing western provider selection");
    }
    static synchronized Selection select(RandomState state, int water, IntBinaryOperator sample) {
        return CACHE.computeIfAbsent(state, ignored -> search(water, sample));
    }

    // Reuse one bounded survey. Deterministic traversal breaks ties.
    static Selection search(int water, IntBinaryOperator sample) {
        int n = 41, stride = STRIDE;
        int[][] h = new int[n][n];
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++)
            h[i][j] = sample.applyAsInt((i - n / 2) * stride, (j - n / 2) * stride);
        Site plain = null;
        int flat = Integer.MAX_VALUE;
        for (int i = 2; i < n - 2; i++) for (int j = 2; j < n - 2; j++) {
            int y = h[i][j], low = y, high = y;
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                int v = h[i + dx][j + dz];
                low = Math.min(v, low);
                high = Math.max(v, high);
            }
            var site = new Site((i - n / 2) * stride, (j - n / 2) * stride, y);
            int cost = high - low + Math.abs(y - water - 12) / 2 + Math.max(0, water - low) * 4;
            if (y >= water + 2 && cost < flat) { flat = cost; plain = site; }
        }
        if (plain == null) throw new IllegalStateException("No plain in survey");
        var alpine = choose(h, water, 4, sample, plain, RIVER);
        var highlands = choose(h, water, 3, sample, plain, RIVER, alpine);
        var hills = choose(h, water, 2, sample, plain, RIVER, alpine, highlands);
        var selected = new Selection(plain, hills, highlands, alpine);
        System.getLogger(SkyforgeClusterSummits.class.getName()).log(System.Logger.Level.INFO,
                "SF-IMP-1526 landscape selection " + selected);
        if (SkyforgeAutomatedAcceptanceHarness.serverMode())
            SkyforgeAutomatedAcceptanceHarness.record(Map.of("scaleAlpine", alpine.toString(),
                    "scaleHills", hills.toString(), "scaleHighlands", highlands.toString(),
                    "scalePlain", plain.toString(), "scaleSurveySamples", n * n + 24));
        return selected;
    }

    // Score the outer ring near each nominal rim and penalize a rising flank
    // or a plateau. Probe just two finalists per profile at chunk spacing.
    private static Site choose(int[][] h, int water, int ordinal, IntBinaryOperator sample, Site... used) {
        int radius = radius(ordinal);
        int target = (int) Math.round(landscape(ordinal).policy(water, radius, DEPTH).maxRise());
        int ring = Math.round((float) radius / STRIDE);
        Site[] finalists = new Site[2];
        int[] costs = {Integer.MAX_VALUE, Integer.MAX_VALUE};
        for (int i = ring; i < h.length - ring; i++) {
            next: for (int j = ring; j < h.length - ring; j++) {
                int rise = h[i][j] - water;
                if (rise <= 8) continue;
                Site site = new Site((i - h.length / 2) * STRIDE, (j - h.length / 2) * STRIDE, h[i][j]);
                for (Site other : used)
                    if (Math.hypot(site.x - other.x, site.z - other.z) < radius + radius(4)) continue next;
                int rimHigh = Integer.MIN_VALUE, drops = 0, higher = 0, submerged = 0;
                for (int dx = -ring; dx <= ring; dx++) for (int dz = -ring; dz <= ring; dz++) {
                    double distance = Math.hypot(dx, dz);
                    if (distance > ring + 0.5) continue;
                    int neighbor = h[i + dx][j + dz] - water;
                    if (distance * STRIDE <= radius) submerged += Math.max(0, -neighbor);
                    higher = Math.max(higher, neighbor - rise);
                    if (distance >= ring - 0.5) {
                        rimHigh = Math.max(rimHigh, neighbor);
                        if (rise - neighbor >= target / 3) drops++;
                    }
                }
                // The ocean-floor samples estimate displaced water in stride-sized
                // cells. Reject oversized upland sites before materialization.
                // The actual connected sheet and saved mask still have hard limits.
                long estimatedWater = (long) submerged * STRIDE * STRIDE;
                if (estimatedWater > SkyforgeClusterLandscape.LIMIT) continue;
                // A source at the cap already loses height in the smooth
                // transition. Prefer a little headroom to double compression.
                int excess = Math.max(0, rise - target);
                int cost = 8 * Math.abs(rise - target) + 24 * excess + 4 * higher + 6 * submerged
                        + Math.max(0, rimHigh - 8) + 5 * Math.max(0, 4 * ring - drops);
                if (cost >= costs[1]) continue;
                int slot = cost < costs[0] ? 0 : 1;
                if (slot == 0) { costs[1] = costs[0]; finalists[1] = finalists[0]; }
                costs[slot] = cost;
                finalists[slot] = site;
            }
        }
        if (finalists[1] == null) throw new IllegalStateException("Insufficient sites for " + landscape(ordinal));
        for (int k = 0; k < 2; k++) {
            Site s = finalists[k];
            for (int step : new int[]{-16, 16}) {
                costs[k] += probeCost(sample.applyAsInt(s.x + step, s.z), s.height, water + target);
                costs[k] += probeCost(sample.applyAsInt(s.x, s.z + step), s.height, water + target);
            }
        }
        return finalists[costs[0] <= costs[1] ? 0 : 1];
    }

    private static int probeCost(int height, int center, int ceiling) {
        return Math.abs(height - center) + 4 * Math.max(0, height - ceiling);
    }

    // Safety limit for a source higher than the largest profile.
    static int profile(int rise, int summitRise) {
        if (rise <= 8) return rise;
        return 8 + (int) Math.round((rise - 8) * Math.min(1.0, 64.0 / Math.max(1, summitRise - 8)));
    }
}
