package io.github.nidaba.skyforge.neoforge1211;

/** Per-island policy, independent of the generator providing the height sample. */
record SkyforgeIslandRelief(int water, int protectedRise, double maxRise, double risePerBlock, Landscape landscape) {
    SkyforgeIslandRelief {
        if (protectedRise < 0 || !Double.isFinite(maxRise) || maxRise <= protectedRise
                || !Double.isFinite(risePerBlock) || risePerBlock <= 0)
            throw new IllegalArgumentException("Invalid island relief");
    }

    enum Landscape {
        PLAIN(0.30, 0.5), VALLEY(1, 1), HILLS(0.625, 0.65), HIGHLANDS(0.75, 1), ALPINE(1, 1.5);

        final double fraction, slope;

        Landscape(double fraction, double slope) {
            this.fraction = fraction;
            this.slope = slope;
        }

        SkyforgeIslandRelief policy(int water, double radius, double depth) {
            return new SkyforgeIslandRelief(water, 8, Math.min(radius * 0.75, depth) * fraction, slope, this);
        }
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
        // Native valleys have no survey normalization. On already normalized
        // uplands use a softer limit to avoid compressing summit detail twice.
        double retained = landscape == Landscape.VALLEY
                ? 0.55 * room * rise / (rise + 0.55 * room)
                        + 0.45 * room * rise / Math.hypot(192, rise)
                : rise * room / Math.sqrt(Math.hypot(rise * rise, room * room));
        return Math.min(original, Math.max(shellFloor, bank + (int) Math.round(retained)));
    }
}
