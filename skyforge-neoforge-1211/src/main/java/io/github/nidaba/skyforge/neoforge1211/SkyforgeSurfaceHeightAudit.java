package io.github.nidaba.skyforge.neoforge1211;

import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/** Compare exposed first-free Y with the exact-volume height used by vegetation. */
final class SkyforgeSurfaceHeightAudit {
    private final Map<String, Integer> counts = new TreeMap<>();

    SkyforgeSurfaceHeightAudit() {
        for (String group : new String[] {"Raised", "Lowered", "Aligned", "Unclaimed"}) {
            counts.put(group + "Samples", 0);
            counts.put(group + "Mismatches", 0);
        }
        counts.put("MaxRise", 0);
        counts.put("MaxCut", 0);
        counts.put("Samples", 0);
        counts.put("Matches", 0);
        counts.put("Mismatches", 0);
    }

    void observe(int actualFirstFree, Optional<Integer> populationFirstFree, boolean matchesBiome) {
        String group = "Unclaimed";
        if (populationFirstFree.isPresent()) {
            int delta = actualFirstFree - populationFirstFree.orElseThrow();
            group = delta > 0 ? "Raised" : delta < 0 ? "Lowered" : "Aligned";
            counts.merge("MaxRise", delta, Math::max);
            counts.merge("MaxCut", -delta, Math::max);
        }
        counts.merge("Samples", 1, Integer::sum);
        counts.merge(group + "Samples", 1, Integer::sum);
        counts.merge(matchesBiome ? "Matches" : "Mismatches", 1, Integer::sum);
        if (!matchesBiome) {
            counts.merge(group + "Mismatches", 1, Integer::sum);
        }
    }

    Map<String, Integer> evidence(String island) {
        var result = new TreeMap<String, Integer>();
        counts.forEach((key, value) -> result.put(island + "SurfaceBiome" + key, value));
        return result;
    }
}
