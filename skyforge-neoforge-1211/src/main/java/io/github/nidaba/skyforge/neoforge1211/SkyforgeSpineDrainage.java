package io.github.nidaba.skyforge.neoforge1211;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.level.ChunkPos;

/** Fresh-server feasibility only. No writes or assumptions about water below the rim. */
final class SkyforgeSpineDrainage {
    record Point(int x, int z) {}
    record Bed(int level, int before, int after, boolean rim, boolean supported) {}
    private record Path(Point outlet, int steps) {}
    private final Map<Point, Bed> beds = new HashMap<>();

    void sample(ChunkPos pos, SkyforgeSurfaceComparison tile, SkyforgeClusterWaterSurvey.Terrain terrain) {
        for (int i = 0; i < 256; i++) {
            var s = tile.sources[i];
            if (s == null || s.depth() == 0) continue;
            int x = pos.getMinBlockX() + (i & 15), z = pos.getMinBlockZ() + (i >> 4);
            boolean supported = true;
            // A one-block channel with a five-block intact floor.
            for (int y = s.formedY(); y >= s.formedY() - 5; y--) {
                if (!terrain.barrier(x, y, z)) {
                    supported = false;
                    break;
                }
            }
            add(new Point(x, z), new Bed(s.nativeY() + s.depth(), s.composedY(), s.formedY(),
                    tile.rimContact[i], supported));
        }
    }

    void add(Point point, Bed bed) {
        if (beds.putIfAbsent(point, bed) != null) throw new IllegalArgumentException("Duplicate bed");
    }

    Map<String, Integer> report() {
        var result = new HashMap<String, Integer>();
        result.put("member3DrainBeds", beds.size());
        result.put("member3DrainRim", (int) beds.values().stream().filter(Bed::rim).count());
        trace(result, "Connected", false, false, false);
        trace(result, "Before", true, true, false);
        trace(result, "After", false, true, false);
        trace(result, "Supported", false, true, true);
        traceFromRim(result, "LipOne", false, true, true, 1);
        traceFromRim(result, "LipTwo", false, true, true, 2);
        traceFromRim(result, "LipFour", false, true, true, 4);
        return result;
    }

    private static int height(Bed b, boolean before) { return before ? b.before : b.after; }

    // Reverse breadth-first search from all true rim contacts. One visit per
    // column handles flat runs without cycles. Sorted seeds settle equal paths.
    private void trace(Map<String, Integer> result, String name, boolean before, boolean grade, boolean shell) {
        traceFromRim(result, name, before, grade, shell, 0);
    }

    // Permit a contiguous unsupported suffix only. Once the reverse search
    // reaches solid ground it cannot cross another gap on the way upstream.
    private void traceFromRim(Map<String, Integer> result, String name, boolean before, boolean grade,
            boolean shell, int lip) {
        var queue = new ArrayDeque<Point>();
        var paths = new HashMap<Point, Path>();
        beds.keySet().stream().filter(p -> beds.get(p).rim && (!shell || lip > 0 || beds.get(p).supported))
                .sorted(java.util.Comparator.comparingInt(Point::x).thenComparingInt(Point::z))
                .forEach(p -> {
                    queue.add(p);
                    paths.put(p, new Path(p, 0));
                });
        int longest = 0, descending = 0, eligible = 0;
        var parent = new HashMap<Point, Point>();
        Point source = null;
        while (!queue.isEmpty()) {
            var p = queue.remove();
            var bed = beds.get(p);
            var path = paths.get(p);
            if (!shell || bed.supported) eligible++;
            if ((!shell || bed.supported) && height(bed, before) > height(beds.get(path.outlet), before)) {
                descending++;
                if (path.steps > longest) {
                    longest = path.steps;
                    source = p;
                }
            }
            for (var q : java.util.List.of(new Point(p.x - 1, p.z), new Point(p.x + 1, p.z),
                    new Point(p.x, p.z - 1), new Point(p.x, p.z + 1))) {
                var next = beds.get(q);
                if (next == null || paths.containsKey(q)
                        || (shell && !next.supported && (bed.supported || path.steps + 1 >= lip))
                        || Math.abs(next.level - bed.level) > 1) continue;
                int drop = height(next, before) - height(bed, before);
                if (grade && (drop < 0 || drop > 2)) continue;
                paths.put(q, new Path(path.outlet, path.steps + 1));
                parent.put(q, p);
                queue.add(q);
            }
        }
        String key = "member3Drain" + name;
        result.put(key, eligible);
        if (!grade) return;
        result.put(key + "Descending", descending);
        result.put(key + "Steps", longest);
        if (source != null) {
            var end = paths.get(source).outlet;
            result.put(key + "X", source.x);
            result.put(key + "Z", source.z);
            result.put(key + "OutletX", end.x);
            result.put(key + "OutletZ", end.z);
            result.put(key + "Drop", height(beds.get(source), before) - height(beds.get(end), before));
            if (lip > 0) {
                Point last = source;
                while (parent.containsKey(last) && beds.get(parent.get(last)).supported) last = parent.get(last);
                result.put(key + "LipLength", paths.get(last).steps);
                result.put(key + "LastX", last.x);
                result.put(key + "LastY", beds.get(last).after);
                result.put(key + "LastZ", last.z);
                result.put(key + "OutletY", beds.get(end).after);
            }
        }
    }
}
