package io.github.nidaba.skyforge.neoforge1211;

/** Resolve the wet/dry transition before the surface strata
 * and ownership claims are materialized. Never create water or extend the island. */
final class SkyforgeClusterFormation {
    private static final int RADIUS = 7;

    // The low byte is contiguous water depth, the signed upper bits are bed Y.
    static int cut(int[] tile, int center, int stride, int top, int minimum, double influence) {
        return cut(tile, center, stride, top, minimum, influence, SkyforgeClusterLake.Y);
    }

    static int cut(int[] tile, int center, int stride, int top, int minimum, double influence, int datum) {
        int abovePool = top - datum;
        int budget = Math.min(top - minimum - 5, abovePool - 4);
        if (budget <= 0 || influence <= 0 || tile[center] == Integer.MIN_VALUE) return 0;
        int wet = 0, dry = 0;
        long weightedSurface = 0;
        for (int dz = -RADIUS; dz <= RADIUS; dz++) {
            for (int dx = -RADIUS; dx <= RADIUS; dx++) {
                int sample = tile[center + dx + dz * stride];
                if (sample == Integer.MIN_VALUE) return 0;
                int weight = (8 - Math.abs(dx)) * (8 - Math.abs(dz));
                int depth = sample & 255;
                if (depth == 0) {
                    dry += weight;
                } else {
                    wet += weight;
                    weightedSurface += (long) weight * ((sample >> 8) + depth);
                }
            }
        }
        if (wet == 0 || dry == 0) return 0;
        double fraction = wet / (double) (wet + dry);
        double rise = (tile[center] >> 8) - weightedSurface / (double) wet;
        // Strength peaks along a shoreline. Leave broad flooded floors, native
        // cliffs, island rims and the coupled cave/lake datum undisturbed.
        double shoulder = 4 * fraction * (1 - fraction);
        double slope = Math.clamp(1 - Math.max(0, rise) / 9, 0, 1);
        double clearance = Math.clamp((abovePool - 4) / 10.0, 0, 1);
        return Math.min(budget, (int) Math.round(5 * shoulder * slope * influence * clearance));
    }
}
