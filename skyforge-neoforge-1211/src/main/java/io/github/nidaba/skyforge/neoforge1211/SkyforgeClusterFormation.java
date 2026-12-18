package io.github.nidaba.skyforge.neoforge1211;

/** Resolve the wet/dry transition before the surface strata
 * and ownership claims are materialized. Never create water or extend the island. */
final class SkyforgeClusterFormation {
    private static final int RADIUS = 7;

    // Only adjoining submerged beds sharing a water level (within one step)
    // contribute. Integrate bonds over the same world-space halo on either side
    // of a chunk boundary. An isolated puddle or diagonal speck has no weight.
    static int corridorCut(int[] tile, int center, int stride, int top, int minimum,
            double influence, int datum, double boundary) {
        int budget = Math.min(top - minimum - 5, top - datum - 4);
        if (budget <= 0 || influence <= 0) return 0;
        int support = 0;
        for (int z = -RADIUS; z <= RADIUS; z++) {
            for (int x = -RADIUS; x <= RADIUS; x++) {
                int i = center + x + z * stride;
                int bed = tile[i];
                if (bed == Integer.MIN_VALUE) return 0;
                if ((bed & 255) == 0) continue;
                int wx = 8 - Math.abs(x), wz = 8 - Math.abs(z);
                if (x < RADIUS) support += Math.min(wx, 8 - Math.abs(x + 1)) * wz * bond(bed, tile[i + 1]);
                if (z < RADIUS) support += wx * Math.min(wz, 8 - Math.abs(z + 1)) * bond(bed, tile[i + stride]);
            }
        }
        // Axis weights sum to 64 for columns and 56 for intervening edges.
        double fraction = support / (2.0 * 56 * 64 * 6);
        double clearance = Math.clamp((boundary - datum - 4) / 10, 0, 1);
        double erosion = 5 * fraction * influence * clearance;
        return Math.clamp(top - ((int) Math.ceil(boundary - erosion) - 1), 0, budget);
    }

    private static int bond(int a, int b) {
        int depth = Math.min(a & 255, b & 255);
        if (depth == 0 || Math.abs((a >> 8) + (a & 255) - (b >> 8) - (b & 255)) > 1) return 0;
        return 2 + Math.min(4, depth);
    }

    // The low byte is contiguous water depth, the signed upper bits are bed Y.
    static int cut(int[] tile, int center, int stride, int top, int minimum, double influence) {
        return cut(tile, center, stride, top, minimum, influence, SkyforgeClusterLake.Y, Double.NaN);
    }

    static int cut(int[] tile, int center, int stride, int top, int minimum, double influence, int datum,
            double boundary) {
        int abovePool = top - datum;
        int budget = Math.min(top - minimum - 5, abovePool - 4);
        if (budget <= 0 || influence <= 0 || tile[center] == Integer.MIN_VALUE) return 0;
        int wet = 0, dry = 0;
        long weightedSurface = 0;
        long weightedBed = 0;
        for (int dz = -RADIUS; dz <= RADIUS; dz++) {
            for (int dx = -RADIUS; dx <= RADIUS; dx++) {
                int sample = tile[center + dx + dz * stride];
                if (sample == Integer.MIN_VALUE) return 0;
                int weight = (8 - Math.abs(dx)) * (8 - Math.abs(dz));
                int depth = sample & 255;
                weightedBed += (long) weight * (sample >> 8);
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
        double water = weightedSurface / (double) wet;
        double rise = (tile[center] >> 8) - water;
        boolean continuous = Double.isFinite(boundary);
        if (continuous) {
            // Smooth local bed steps but taper back to the native cliff veto.
            double neighborhood = weightedBed / (double) (wet + dry) - water;
            rise = Math.max(neighborhood, 2 * rise - 9);
        }
        // Strength peaks along a shoreline. Leave broad flooded floors, native
        // cliffs, island rims and the coupled cave/lake datum undisturbed.
        double shoulder = 4 * fraction * (1 - fraction);
        double slope = Math.clamp(1 - Math.max(0, rise) / 9, 0, 1);
        double height = continuous ? boundary - datum : abovePool;
        double clearance = Math.clamp((height - 4) / 10.0, 0, 1);
        double erosion = 5 * shoulder * slope * influence * clearance;
        // Apply erosion before taking the highest strictly interior voxel.
        int blocks = continuous ? top - ((int) Math.ceil(boundary - erosion) - 1) : (int) Math.round(erosion);
        return Math.clamp(blocks, 0, budget);
    }
}
