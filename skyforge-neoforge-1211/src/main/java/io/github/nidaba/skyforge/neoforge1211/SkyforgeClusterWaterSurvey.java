package io.github.nidaba.skyforge.neoforge1211;

import java.util.Comparator;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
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

    private record Bed(int top, int depth, net.minecraft.resources.ResourceLocation sediment, int nativeTop, boolean river) {
        boolean wet() { return depth > 0; }
    }
    private record Spill(Point point, int height) {}
    private final Map<Point, Bed> beds = new HashMap<>();

    record Fill(int x, int z, int floor) {}

    // Reconstruct the entire connected component from the selected anchor. Never
    // truncate at a chunk edge, an obstruction, or a dry provider column.
    List<Fill> connectedFill(int x, int y, int z, Terrain terrain) {
        Point anchor = new Point(x, z);
        if (!beds.containsKey(anchor) || beds.get(anchor).top >= y) return List.of();
        var queue = new ArrayDeque<Point>();
        var seen = new HashSet<Point>();
        var points = new ArrayList<Point>();
        queue.add(anchor);
        seen.add(anchor);
        int wet = 0;
        while (!queue.isEmpty()) {
            var point = queue.remove();
            points.add(point);
            if (beds.get(point).wet()) wet++;
            for (int d = 0; d < 4; d++) {
                var neighbor = point.neighbor(d);
                var bed = beds.get(neighbor);
                if (bed == null) return List.of();
                if (bed.top < y && seen.add(neighbor)) queue.add(neighbor);
            }
        }
        var pool = inspect(terrain, points, y, wet);
        if (pool == null || pool.occupied != 0 || wet * 2 <= points.size()) return List.of();
        return points.stream().map(p -> new Fill(p.x, p.z, beds.get(p).top)).toList();
    }

    void add(int x, int z, int top, boolean wet) {
        add(x, z, top, wet, null);
    }

    void add(int x, int z, int top, boolean wet, net.minecraft.resources.ResourceLocation sediment) {
        add(x, z, top, wet ? 1 : 0, sediment);
    }

    int depth(int x, int z) {
        var bed = beds.get(new Point(x, z));
        return bed == null ? 0 : bed.depth;
    }

    void add(int x, int z, int top, int depth, net.minecraft.resources.ResourceLocation sediment) {
        add(x, z, top, depth, sediment, Integer.MIN_VALUE);
    }

    void add(int x, int z, int top, int depth, net.minecraft.resources.ResourceLocation sediment, int nativeTop) {
        add(x, z, top, depth, sediment, nativeTop, false);
    }

    boolean river(int x, int z) {
        var bed = beds.get(new Point(x, z));
        return bed != null && bed.wet() && bed.river;
    }

    void add(int x, int z, int top, int depth, net.minecraft.resources.ResourceLocation sediment, int nativeTop,
            boolean river) {
        if (beds.putIfAbsent(new Point(x, z), new Bed(top, depth, depth > 0 ? sediment : null, nativeTop, river)) != null) {
            throw new IllegalArgumentException("duplicate island water survey column");
        }
    }

    int nativeTop(int x, int z) {
        var bed = beds.get(new Point(x, z));
        return bed == null ? Integer.MIN_VALUE : bed.nativeTop;
    }

    net.minecraft.resources.ResourceLocation sediment(int x, int z) {
        var bed = beds.get(new Point(x, z));
        return bed == null ? null : bed.sediment;
    }

    int top(int x, int z) {
        var bed = beds.get(new Point(x, z));
        return bed == null ? Integer.MIN_VALUE : bed.top;
    }

    Map<String, Integer> evidence(String island) {
        return evidence(island, null);
    }

    interface Terrain {
        boolean barrier(int x, int y, int z);
        boolean empty(int x, int y, int z);
        default boolean vegetation(int x, int y, int z) { return false; }
    }

    Map<String, Integer> evidence(String island, Terrain terrain) {
        var result = new HashMap<String, Integer>();
        survey(island, terrain, result);
        return result;
    }

    record Choice(int y, List<Fill> columns) {}

    // Select the largest intact provider component, not a path through it. Reject
    // open boundaries and any flood that would submerge originally dry ground.
    Choice landscape(int y, Terrain terrain) {
        return landscape(y, terrain, false);
    }

    Choice landscape(int y, Terrain terrain, boolean allComponents) {
        var seen = new HashSet<Point>();
        var selected = new ArrayList<Fill>();
        int cells = 0;
        for (var start : beds.keySet().stream().sorted(Comparator.comparingInt(Point::x)
                .thenComparingInt(Point::z)).toList()) {
            if (beds.get(start).top >= y || !seen.add(start)) continue;
            var queue = new ArrayDeque<Point>();
            var points = new ArrayList<Point>();
            queue.add(start);
            boolean valid = true;
            while (!queue.isEmpty()) {
                var p = queue.remove();
                points.add(p);
                var bed = beds.get(p);
                if (bed.depth < y - bed.top) valid = false;
                for (int d = 0; d < 4; d++) {
                    var q = p.neighbor(d);
                    var other = beds.get(q);
                    if (other == null) valid = false;
                    else if (other.top < y && seen.add(q)) queue.add(q);
                }
            }
            if (!valid || (!allComponents && points.size() <= selected.size())) {
                if (allComponents && points.size() > 100)
                    System.getLogger(getClass().getName()).log(System.Logger.Level.INFO,
                            "Rejected open or unsupported native sheet at " + start + " columns=" + points.size());
                continue;
            }
            var pool = inspect(terrain, points, y, points.size());
            if (pool == null || pool.occupied != 0 || pool.volume > SkyforgeClusterLandscape.LIMIT) {
                if (allComponents && points.size() > 100)
                    System.getLogger(getClass().getName()).log(System.Logger.Level.INFO,
                            "Rejected native sheet at " + start + " columns=" + points.size() + " pool=" + pool);
                continue;
            }
            if (!allComponents) {
                selected.clear();
                cells = 0;
            }
            if (cells + pool.volume > SkyforgeClusterLandscape.LIMIT)
                throw new IllegalStateException("Native water exceeds member mask budget at " + start
                        + " cells=" + cells + " additional=" + pool.volume);
            cells += pool.volume;
            for (var p : points) selected.add(new Fill(p.x, p.z, beds.get(p).top));
        }
        return new Choice(y, List.copyOf(selected));
    }

    boolean stillValid(Choice choice, Terrain terrain) {
        var start = choice.columns.getFirst();
        return connectedFill(start.x, choice.y, start.z, terrain).equals(choice.columns);
    }

    // The selected level cannot exceed eight blocks above the lowest bed.
    // Keep the full spill range for diagnostics, including rejected deep pools.
    private static final int MAX_DEPTH = 8;

    // Select from the actual spill levels, with no prescribed anchor or water Y.
    Choice choose(Terrain terrain) {
        var pool = survey("", terrain, null);
        if (pool == null) return null;
        var fill = connectedFill(pool.anchor.x, pool.y, pool.anchor.z, terrain);
        return fill.size() == pool.area ? new Choice(pool.y, fill) : null;
    }

    // Rank against immutable columns only. Absence of a physical obstacle
    // is a hypothesis until the server checks every wall, floor and water cell.
    static final class Search {
        private static final Terrain CLEAR = new Terrain() {
            public boolean barrier(int x, int y, int z) { return true; }
            public boolean empty(int x, int y, int z) { return true; }
        };
        private final java.util.concurrent.CompletableFuture<Choice> candidate;

        Search(SkyforgeClusterWaterSurvey survey) {
            var snapshot = new SkyforgeClusterWaterSurvey();
            snapshot.beds.putAll(survey.beds);
            candidate = java.util.concurrent.CompletableFuture.supplyAsync(() -> snapshot.choose(CLEAR));
        }

        boolean ready() { return candidate.isDone(); }
    }

    Choice finish(Search search, Terrain terrain) {
        if (!search.ready()) throw new IllegalStateException("Flood pending");
        var choice = search.candidate.join();
        if (choice == null || stillValid(choice, terrain)) return choice;
        // A physical obstruction may leave a different pool eligible.
        return choose(terrain);
    }

    private Pool survey(String island, Terrain terrain, Map<String, Integer> result) {
        var levels = flood(island, terrain != null, result);
        return terrain == null ? null : analyze(island, terrain, levels, result);
    }

    private Map<Integer, HashSet<Point>> flood(String island, boolean layers, Map<String, Integer> result) {
        var levels = new HashMap<Integer, HashSet<Point>>();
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
                    if (layers) {
                        int high = result == null ? Math.min(spill, bed.top() + MAX_DEPTH) : spill;
                        for (int y = bed.top() + 1; y <= high; y++) {
                            levels.computeIfAbsent(y, ignored -> new HashSet<>()).add(neighbor);
                        }
                    }
                    enclosed++;
                    if (bed.wet()) overlap++;
                    maxDepth = Math.max(maxDepth, spill - bed.top());
                }
                queue.add(new Spill(neighbor, spill));
            }
        }
        if (result != null) result.putAll(Map.of(island + "SurveyColumns", beds.size(),
                island + "ProviderWaterBeds", wet,
                island + "DepressionColumns", enclosed,
                island + "WetDepressionColumns", overlap,
                island + "MaxSpillDepth", maxDepth));
        return levels;
    }

    // A candidate includes the entire connected pool at one Y, even where the
    // provider was dry. Trimming those cells could leave an open side.
    private Pool analyze(String island, Terrain terrain, Map<Integer, HashSet<Point>> levels,
            Map<String, Integer> result) {
        Pool selected = null;
        Pool largest = null;
        Pool clear = null;
        Pool shallow = null;
        Pool majority = null;
        int rejected = 0;
        for (var level : levels.entrySet()) {
            int y = level.getKey();
            var remaining = level.getValue();
            for (Point start : List.copyOf(remaining)) {
                if (!remaining.remove(start)) continue;
                var queue = new ArrayDeque<Point>();
                var points = new ArrayList<Point>();
                queue.add(start);
                int wet = 0;
                boolean tooDeep = false;
                while (!queue.isEmpty()) {
                    Point point = queue.remove();
                    points.add(point);
                    if (beds.get(point).wet()) wet++;
                    for (int d = 0; d < 4; d++) {
                        Point neighbor = point.neighbor(d);
                        // A depth-capped layer can omit a deeper member. Reject
                        // every fragment touching it instead of trimming the pool.
                        if (result == null && beds.get(neighbor).top < y - MAX_DEPTH) tooDeep = true;
                        if (remaining.remove(neighbor)) queue.add(neighbor);
                    }
                }
                if (tooDeep || wet == 0) continue;
                // Placement only needs contenders. Avoid physical block reads for
                // deep, oversized or inferior pools. Diagnostics still inspect all.
                if (result == null) {
                    if (points.size() < 16 || wet * 2 <= points.size()
                            || (selected != null && wet < selected.wet)) continue;
                    int volume = 0;
                    for (var point : points) {
                        int depth = y - beds.get(point).top;
                        if (depth > 8) {
                            volume = 4097;
                            break;
                        }
                        volume += depth;
                    }
                    if (volume > 4096) continue;
                }
                Pool pool = inspect(terrain, points, y, wet);
                if (pool == null) {
                    rejected++;
                    continue;
                }
                if (pool.betterThan(largest)) largest = pool;
                if (pool.occupied == 0 && pool.betterThan(clear)) clear = pool;
                if (pool.occupied == 0 && pool.depth <= 8 && pool.area >= 16 && pool.volume <= 4096
                        && pool.wet * 2 > pool.area && pool.betterThan(selected)) selected = pool;
                // Diagnostic comparisons only. Do not silently treat every depression
                // as provider water or assume these depths are approved design limits.
                if (pool.occupied == pool.vegetation && pool.depth <= 8 && pool.betterThan(shallow)) {
                    shallow = pool;
                }
                if (pool.occupied == pool.vegetation && pool.wet * 2 > pool.area && pool.betterThan(majority)) {
                    majority = pool;
                }
            }
        }
        if (result == null) return selected;
        result.put(island + "RejectedPoolLevels", rejected);
        result.put(island + "BoundedPoolArea", largest == null ? 0 : largest.area);
        result.put(island + "ClearPoolArea", clear == null ? 0 : clear.area);
        if (largest != null) largest.record(island + "BoundedPool", result);
        if (clear != null) clear.record(island + "ClearPool", result);
        if (shallow != null) shallow.record(island + "ShallowPool", result);
        if (majority != null) majority.record(island + "MajorityPool", result);
        return selected;
    }

    // Reverse flow from the entire shoreline. Only measured, cardinal, level or
    // gently descending routes qualify. This measures possible feeders, not runoff.
    List<Fill> feeder(Choice lake) {
        return feeder(lake, null);
    }

    record Reach(int x, int z, int floor, int surface) {}

    private int bankLevel(Point p, int y) {
        int h = beds.get(p).top;
        for (int d = 0; d < 4; d++) {
            var side = beds.get(p.neighbor(d));
            if (side == null) return Integer.MIN_VALUE;
            h = Math.min(h, Math.max(y, side.top));
        }
        return h;
    }

    List<Reach> channel(Choice lake, Terrain terrain) {
        return feeder(lake, terrain).stream().map(c -> new Reach(c.x, c.z, c.floor,
                bankLevel(new Point(c.x, c.z), lake.y))).toList();
    }

    private List<Fill> feeder(Choice lake, Terrain terrain) {
        var queue = new ArrayDeque<Point>();
        var downstream = new HashMap<Point, Point>();
        lake.columns.stream().sorted(Comparator.comparingInt(Fill::x).thenComparingInt(Fill::z))
                .forEach(c -> {
                    var p = new Point(c.x, c.z);
                    downstream.put(p, p);
                    queue.add(p);
                });
        Point source = null;
        var scores = new HashMap<Point, Integer>();
        int best = 0;
        while (!queue.isEmpty()) {
            var p = queue.remove();
            int h = downstream.get(p).equals(p) ? lake.y
                    : terrain == null ? beds.get(p).top : bankLevel(p, lake.y);
            int score = scores.getOrDefault(p, 0);
            if (h > lake.y && score >= best) {
                source = p;
                best = score;
            }
            for (int d = 0; d < 4; d++) {
                var next = p.neighbor(d);
                var b = beds.get(next);
                if (b == null || b.top < h || downstream.containsKey(next)) continue;
                int surface = terrain == null ? b.top : bankLevel(next, lake.y);
                if (surface < h || surface > h + 2 || b.top - h > 4) continue;
                if (terrain != null && !cuttable(terrain, next, b.top, h)) continue;
                downstream.put(next, p);
                // Reward connected stretches of submerged provider relief. A dry
                // highland tributary remains eligible where the provider has no river.
                scores.put(next, score + 1 + (terrain == null ? 0 : Math.min(4, b.depth)));
                queue.add(next);
            }
        }
        var route = new ArrayList<Fill>();
        for (var p = source; p != null && !p.equals(downstream.get(p)); p = downstream.get(p)) {
            route.add(new Fill(p.x, p.z, beds.get(p).top));
        }
        return List.copyOf(route);
    }

    private boolean cuttable(Terrain terrain, Point p, int top, int bottom) {
        if (!terrain.empty(p.x, top + 1, p.z)) return false;
        for (int y = bottom - 2; y <= top; y++) {
            if (!terrain.barrier(p.x, y, p.z)) return false;
        }
        return true;
    }

    private Pool inspect(Terrain terrain, List<Point> points, int y, int wet) {
        int occupied = 0;
        int vegetation = 0;
        int volume = 0;
        int depth = 0;
        Point anchor = points.getFirst();
        for (Point p : points) {
            int floor = beds.get(p).top;
            if (!terrain.barrier(p.x, floor, p.z) || !terrain.barrier(p.x, floor - 1, p.z)) return null;
            if (p.x < anchor.x || (p.x == anchor.x && p.z < anchor.z)) anchor = p;
            depth = Math.max(depth, y - floor);
            volume += y - floor;
            for (int h = floor + 1; h <= y; h++) {
                if (!terrain.empty(p.x, h, p.z)) {
                    occupied++;
                    if (terrain.vegetation(p.x, h, p.z)) vegetation++;
                }
            }
            for (int d = 0; d < 4; d++) {
                Point adjacent = p.neighbor(d);
                Bed wall = beds.get(adjacent);
                if (wall == null) return null;
                for (int h = floor + 1; h <= Math.min(wall.top, y); h++) {
                    if (!terrain.barrier(adjacent.x, h, adjacent.z)) return null;
                }
            }
        }
        return new Pool(anchor, y, points.size(), wet, volume, depth, occupied, vegetation);
    }

    private record Pool(Point anchor, int y, int area, int wet, int volume, int depth, int occupied, int vegetation) {
        boolean betterThan(Pool previous) {
            if (previous == null || wet != previous.wet) return previous == null || wet > previous.wet;
            if (area != previous.area) return area < previous.area;
            if (y != previous.y) return y < previous.y;
            return anchor.x != previous.anchor.x ? anchor.x < previous.anchor.x : anchor.z < previous.anchor.z;
        }

        void record(String prefix, Map<String, Integer> result) {
            result.put(prefix + "Area", area);
            result.put(prefix + "Vegetation", vegetation);
            result.put(prefix + "X", anchor.x);
            result.put(prefix + "Y", y);
            result.put(prefix + "Z", anchor.z);
            result.put(prefix + "Wet", wet);
            result.put(prefix + "Volume", volume);
            result.put(prefix + "Depth", depth);
            result.put(prefix + "Occupied", occupied);
        }
    }
}
