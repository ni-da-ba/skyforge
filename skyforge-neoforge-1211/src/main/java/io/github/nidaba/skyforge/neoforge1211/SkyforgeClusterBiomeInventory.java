package io.github.nidaba.skyforge.neoforge1211;

import java.util.ArrayList;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.GenerationStep;

/** Audit final biome contents without authorizing any feature writes. Preserve
 * order, duplicates and inline features, including additions from mods. */
final class SkyforgeClusterBiomeInventory {
    private final Map<String, Integer> samples = new TreeMap<>();
    private final Map<String, Biome> biomes = new TreeMap<>();

    void observe(Holder<Biome> biome) {
        String id = biome.unwrapKey().orElseThrow().location().toString();
        samples.merge(id, 1, Integer::sum);
        biomes.putIfAbsent(id, biome.value());
    }

    void record(String label) {
        var report = new TreeMap<String, Object>();
        report.put(label + "Samples", samples.values().stream().mapToInt(Integer::intValue).sum());
        report.put(label + "Biomes", samples);
        var stages = GenerationStep.Decoration.values();
        biomes.forEach((id, biome) -> {
            var steps = biome.getGenerationSettings().features();
            for (int i = 0; i < steps.size(); i++) {
                var entries = new ArrayList<String>();
                for (var holder : steps.get(i)) {
                    var feature = holder.value().feature().value().feature();
                    String name = holder.unwrapKey().map(k -> k.location().toString()).orElse("inline");
                    entries.add(name + "/" + BuiltInRegistries.FEATURE.getKey(feature));
                }
                if (!entries.isEmpty()) report.put("clusterRegistry." + id + "."
                        + (i < stages.length ? stages[i].name() : Integer.toString(i)), entries);
            }
        });
        SkyforgeAutomatedAcceptanceHarness.record(report);
    }
}
