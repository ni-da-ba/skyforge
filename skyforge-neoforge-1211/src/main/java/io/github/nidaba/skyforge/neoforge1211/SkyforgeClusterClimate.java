package io.github.nidaba.skyforge.neoforge1211;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;

/** Natural-cluster trial. Sample the destination climate at local water level
 * so transferred terrain does not import the donor site's regional climate. */
final class SkyforgeClusterClimate {
    private final int datum, cx, cz, radius;
    private final int controlDx, controlDz;
    private final Climate.Sampler sampler;
    private final Map<Long, Integer> distanceSquared;
    private final Map<Long, Site> sites = new HashMap<>();

    SkyforgeClusterClimate(ServerLevel level, int ordinal, Set<Long> wet) {
        datum = SkyforgeClusterSummits.water(ordinal);
        cx = SkyforgeClusterSummits.centerX(ordinal);
        cz = SkyforgeClusterSummits.centerZ(ordinal);
        radius = SkyforgeClusterSummits.hubRadius(ordinal);
        int reference = SkyforgeClusterSummits.profileOrdinal(ordinal);
        controlDx = (SkyforgeClusterSummits.centerX(reference) - cx) / 4;
        controlDz = (SkyforgeClusterSummits.centerZ(reference) - cz) / 4;
        sampler = level.getChunkSource().randomState().sampler();
        distanceSquared = distances(wet);
    }

    // Sparse nearest-river distance in quart coordinates. A 32-block falloff
    // avoids a single hard boundary shared by all vegetation types.
    static Map<Long, Integer> distances(Set<Long> wet) {
        var distances = new HashMap<Long, Integer>();
        for (long key : wet) {
            var q = BlockPos.of(key);
            for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) {
                int d = dx * dx + dz * dz;
                if (d < 64) distances.merge(q.offset(dx, 0, dz).asLong(), d, Math::min);
            }
        }
        return distances;
    }

    Site site(int x, int z) {
        long key = BlockPos.asLong(x, 0, z);
        return sites.computeIfAbsent(key, k -> {
            var point = sampler.sample(x, datum >> 2, z);
            double rim = Math.hypot(x * 4 + 2 - cx, z * 4 + 2 - cz) / radius;
            double river = 1 - Math.sqrt(distanceSquared.getOrDefault(k, 64)) / 8;
            return new Site(Climate.unquantizeCoord(point.temperature()), Climate.unquantizeCoord(point.humidity()),
                    Math.clamp((rim - 0.4) / 0.6, 0, 1), river);
        });
    }

    // Counterfactual on the same actual eastern surface. Hold relief, river
    // distance and exposure fixed and vary only the two provider climate axes.
    Site westControl(int qx, int qz, Site east) {
        var point = sampler.sample(qx + controlDx, datum >> 2, qz + controlDz);
        return new Site(Climate.unquantizeCoord(point.temperature()), Climate.unquantizeCoord(point.humidity()),
                east.exposure(), east.river());
    }

    ResourceKey<Biome> region(ResourceKey<Biome> base, int top, int qx, int qz) {
        if (top < datum + 6) return base;
        return site(qx, qz).select(base, top - datum);
    }

    record Site(double temperature, double humidity, double exposure, double river) {
        ResourceKey<Biome> select(ResourceKey<Biome> base, int relief) {
            if (relief < 6) return base;
            // Convert climate offsets into bounded shifts of local vegetation
            // bands. Positive warmth and shelter raise the tree line.
            double warmth = Math.clamp(temperature, -1, 1);
            double moisture = Math.clamp(humidity + 0.8 * river - 0.35 * exposure, -1, 1);
            double woodland = 5 * warmth + 4 * moisture - 5 * exposure;
            if (base.equals(Biomes.TAIGA)) {
                if (relief >= 36 + woodland) return Biomes.MEADOW;
                if (river > 0 && 24 * river + woodland >= 6 && relief <= 24 + woodland)
                    return Biomes.BIRCH_FOREST;
            } else if (base.equals(Biomes.BIRCH_FOREST)) {
                if (relief >= 10 + 20 * river - 0.6 * woodland) return Biomes.FLOWER_FOREST;
            } else if (base.equals(Biomes.MEADOW)) {
                if (relief >= 15 - 0.7 * woodland) return Biomes.CHERRY_GROVE;
            }
            return base;
        }
    }
}
