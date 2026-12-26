package io.github.nidaba.skyforge.neoforge1211;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

/** Opt-in origin-chunk field. The primary biome keeps its feature order and
 * seeds. Secondary lists contribute only occurrences missing from that list. */
interface SkyforgeSurfaceBiomePalette extends SkyforgeExactVolumeBiomeResolver {
    Set<ResourceKey<Biome>> surfaceKeys();

    static <T> List<T> union(List<T> primary, List<T> secondary) {
        var result = new ArrayList<>(primary);
        var remaining = new HashMap<T, Integer>();
        for (T item : primary) remaining.merge(item, 1, Integer::sum);
        for (T item : secondary) {
            if (remaining.getOrDefault(item, 0) > 0) remaining.merge(item, -1, Integer::sum);
            else result.add(item);
        }
        return result;
    }
}
