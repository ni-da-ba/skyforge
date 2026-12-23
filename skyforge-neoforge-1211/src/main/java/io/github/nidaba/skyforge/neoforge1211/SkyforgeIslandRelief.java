package io.github.nidaba.skyforge.neoforge1211;

/** Per-island policy, independent of the generator providing the height sample. */
record SkyforgeIslandRelief(int water, int protectedRise, double maxRise, double risePerBlock) {
    SkyforgeIslandRelief {
        if (protectedRise < 0 || !Double.isFinite(maxRise) || maxRise <= protectedRise
                || !Double.isFinite(risePerBlock) || risePerBlock <= 0)
            throw new IllegalArgumentException("Invalid island relief");
    }

    static SkyforgeIslandRelief valley(int water, double radius, double depth) {
        return new SkyforgeIslandRelief(water, 8, Math.min(radius * 0.75, depth), 1.0);
    }

    // Compress only the excess above the shore. The available height increases
    // with real horizontal clearance. Smooth saturation avoids a hard contour
    // where an edge limit or an island-wide limit would clip the source.
    int adapt(int original, double clearance, int shellFloor) {
        int bank = water + protectedRise;
        if (original <= bank || clearance <= 1) return original;
        double rise = original - bank;
        double space = (clearance - 1) * risePerBlock;
        double span = maxRise - protectedRise;
        double room = space * span / Math.hypot(space, span);
        // A pure saturation curve would make every tall ridge follow the same
        // contour of the footprint. Keep a second, slower response to source height.
        double retained = 0.55 * room * rise / (rise + 0.55 * room)
                + 0.45 * room * rise / Math.hypot(192, rise);
        return Math.min(original, Math.max(shellFloor, bank + (int) Math.round(retained)));
    }
}
