package io.github.nidaba.skyforge.neoforge1211;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.PriorityQueue;

/** Read-only topography diagnostic. A closed height depression alone cannot authorize fluid writes. */
final class SkyforgeClusterWaterSurvey {
    private record Point(int x, int z) {
        Point neighbor(int direction) {
            return switch (direction) {
                case 0 -> new Point(x - 1, z);
                case 1 -> new Point(x + 1, z);
                case 2 -> new Point(x, z - 1);
                default -> new Point(x, z + 1);
            };
        }
    }

    private record Bed(int top, boolean wet) {}
    private record Spill(Point point, int height) {}
    private final Map<Point, Bed> beds = new HashMap<>();

    void add(int x, int z, int top, boolean wet) {
        if (beds.putIfAbsent(new Point(x, z), new Bed(top, wet)) != null) {
            throw new IllegalArgumentException("duplicate island water survey column");
        }
    }

    Map<String, Integer> evidence(String island) {
        // Flood inward from every gap, including unsurveyed chunks and internal voids.
        // The lowest reachable rim determines spill elevation, independent of sea level.
        var queue = new PriorityQueue<Spill>(Comparator.comparingInt(Spill::height));
        var visited = new HashSet<Point>();
        int wet = 0;
        for (var entry : beds.entrySet()) {
            var point = entry.getKey();
            if (entry.getValue().wet()) wet++;
            for (int d = 0; d < 4; d++) {
                if (!beds.containsKey(point.neighbor(d))) {
                    visited.add(point);
                    queue.add(new Spill(point, entry.getValue().top()));
                    break;
                }
            }
        }
        int enclosed = 0;
        int overlap = 0;
        int maxDepth = 0;
        while (!queue.isEmpty()) {
            Spill current = queue.remove();
            for (int d = 0; d < 4; d++) {
                Point neighbor = current.point().neighbor(d);
                Bed bed = beds.get(neighbor);
                if (bed == null || !visited.add(neighbor)) continue;
                int spill = Math.max(current.height(), bed.top());
                if (spill > bed.top()) {
                    enclosed++;
                    if (bed.wet()) overlap++;
                    maxDepth = Math.max(maxDepth, spill - bed.top());
                }
                queue.add(new Spill(neighbor, spill));
            }
        }
        return Map.of(island + "SurveyColumns", beds.size(),
                island + "ProviderWaterBeds", wet,
                island + "DepressionColumns", enclosed,
                island + "WetDepressionColumns", overlap,
                island + "MaxSpillDepth", maxDepth);
    }
}
