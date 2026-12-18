package io.github.nidaba.skyforge.neoforge1211;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

/** One surveyed Spine corridor. Only the search window is fixture-specific. */
final class SkyforgeSpineRiver {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    record Site(int x, int z) {
        Site step(Direction d) { return new Site(x + d.getStepX(), z + d.getStepZ()); }
        BlockPos at(int y) { return new BlockPos(x, y, z); }
    }
    private record Visit(Site site, int cost) {}
    private final SkyforgeClusterWaterSurvey survey;
    private final SkyforgeClusterWaterSurvey.Terrain terrain;
    private final Map<Site, Integer> heights = new LinkedHashMap<>();
    private final Map<Site, Integer> bottoms = new HashMap<>();
    private final Set<Site> pool = new HashSet<>();
    private final List<Site> route = new ArrayList<>();
    private int datum;

    SkyforgeSpineRiver(SkyforgeClusterWaterSurvey survey, SkyforgeClusterWaterSurvey.Terrain terrain) {
        this.survey = survey;
        this.terrain = terrain;
    }

    private int top(Site p) { return survey.top(p.x, p.z); }
    private int depth(Site p) { return survey.depth(p.x, p.z); }
    private boolean sameSheet(Site p, Site q) {
        int a = survey.nativeTop(p.x, p.z), b = survey.nativeTop(q.x, q.z);
        return a != Integer.MIN_VALUE && b != Integer.MIN_VALUE && depth(p) > 0 && depth(q) > 0
                && a + depth(p) == b + depth(q);
    }
    private int grade(Site p) {
        int y = top(p);
        for (var d : Direction.Plane.HORIZONTAL) y = Math.min(y, top(p.step(d)));
        return y;
    }

    private boolean supported(Site p, int bottom) {
        int h = top(p);
        if (h < bottom || h - bottom > 7 || !terrain.empty(p.x, h + 1, p.z)) return false;
        for (int y = bottom - 5; y <= h; y++) if (!terrain.barrier(p.x, y, p.z)) return false;
        return true;
    }

    // Reverse search, preferring submerged beds, low cross-sections and shallow cuts.
    boolean plan() {
        Site mouth = null;
        int best = Integer.MIN_VALUE;
        for (int x = 1156; x <= 1162; x++) {
            for (int z = 53; z <= 56; z++) {
                var p = new Site(x, z);
                int h = grade(p);
                if (h < 186 || h > 189 || depth(p) == 0 || !supported(p, h - 3)) continue;
                int score = 3 * Math.min(depth(p), 6) + z - 2 * (top(p) - h);
                if (score > best) { mouth = p; best = score; }
            }
        }
        if (mouth == null) return false;
        datum = grade(mouth) - 3;
        var queue = new ArrayDeque<Site>();
        queue.add(mouth.step(Direction.SOUTH));
        while (!queue.isEmpty()) {
            var p = queue.remove();
            int dx = p.x - mouth.x, dz = p.z - mouth.z;
            if (pool.contains(p) || dz < 1 || dz > 7 || Math.abs(dx) > 6) continue;
            double radius = Math.hypot(dx + 0.35 * dz, dz - 3.5);
            double extent = 3.2 + 0.25 * Math.min(5, depth(p)) + 0.65 * SkyforgeClusterLakeBed.patch(p.at(datum));
            if (radius > extent && !(dz == 1 && dx == 0)) continue;
            int bottom = datum - (radius < extent * 0.56 ? 2 : radius < extent * 0.81 ? 1 : 0);
            if (grade(p) < datum || !supported(p, bottom)) continue;
            pool.add(p);
            heights.put(p, datum);
            bottoms.put(p, bottom);
            for (var d : Direction.Plane.HORIZONTAL) queue.add(p.step(d));
        }
        if (pool.size() < 16 || !pool.contains(mouth.step(Direction.SOUTH))) return false;
        var costs = new HashMap<Site, Integer>();
        var downstream = new HashMap<Site, Site>();
        var open = new PriorityQueue<>(Comparator.comparingInt(Visit::cost)
                .thenComparingInt(v -> v.site.x).thenComparingInt(v -> v.site.z));
        open.add(new Visit(mouth, 0));
        costs.put(mouth, 0);
        Site source = null;
        best = Integer.MIN_VALUE;
        while (!open.isEmpty()) {
            var v = open.remove();
            var p = v.site;
            if (costs.get(p) != v.cost) continue;
            int y = grade(p);
            int score = 10 * (y - datum) + 4 * (mouth.z - p.z) + Math.min(depth(p), 6) - v.cost / 5;
            if (p.z < mouth.z - 36 && depth(p) > 0 && score > best) { source = p; best = score; }
            for (var d : Direction.Plane.HORIZONTAL) {
                var q = p.step(d);
                if (q.z > mouth.z || q.z < -20 || Math.abs(q.x - mouth.x) > 45) continue;
                int h = grade(q);
                if (h < y || h > y + 2 || top(q) - y > 4 || !sameSheet(p, q)) continue;
                int cost = v.cost + 10 - Math.min(6, depth(q)) + 2 * (top(q) - h);
                if (cost >= costs.getOrDefault(q, Integer.MAX_VALUE) || !supported(q, y)) continue;
                costs.put(q, cost);
                downstream.put(q, p);
                open.add(new Visit(q, cost));
            }
        }
        if (source == null) return false;
        for (var p = source; p != null; p = downstream.get(p)) {
            route.add(p);
            heights.put(p, grade(p));
            bottoms.put(p, p.equals(mouth) ? datum : grade(downstream.get(p)));
        }
        // Project the connected provider water sheet onto each safe reach.
        // Expand all reaches together so the upstream end cannot claim a whole flat.
        var front = new ArrayDeque<Site>();
        for (var p : route) {
            if (bottoms.get(p).equals(heights.get(p))) front.add(p);
        }
        while (!front.isEmpty()) {
            var p = front.remove();
            int y = heights.get(p);
            for (var d : Direction.Plane.HORIZONTAL) {
                var q = p.step(d);
                if (q.z > mouth.z || q.z < -64 || Math.abs((q.x >> 4) - (1176 >> 4)) > 4
                        || heights.containsKey(q) || !sameSheet(p, q)
                        || grade(q) < y || top(q) > y + 2 || !supported(q, y)) continue;
                boolean conflict = false;
                for (var side : Direction.Plane.HORIZONTAL) {
                    var n = q.step(side);
                    if (pool.contains(n) || (heights.containsKey(n) && Math.abs(heights.get(n) - y) > 1)) {
                        conflict = true;
                        break;
                    }
                }
                if (conflict) continue;
                heights.put(q, y);
                bottoms.put(q, y);
                front.add(q);
            }
        }
        // Preserve actual bed depth wherever shell and outlet permit. Keep the
        // falling columns intact so every shelf drains back through a source.
        int cells = 0;
        for (var p : heights.keySet()) {
            if (pool.contains(p)) continue;
            int y = heights.get(p);
            if (bottoms.get(p) == y) {
                int low = Math.max(datum, Math.max(top(p) - 7, y + 1 - depth(p)));
                while (low < y && !supported(p, low)) low++;
                bottoms.put(p, low);
            }
            cells += y - bottoms.get(p) + 1;
            if (cells > SkyforgeClusterStream.SPINE_LIMIT) return false;
        }
        return true;
    }

    int length() { return route.size(); }
    int area() { return pool.size(); }
    int channelDepth(int x, int z) {
        var p = new Site(x, z);
        return heights.containsKey(p) && !pool.contains(p) ? heights.get(p) - bottoms.get(p) + 1 : 0;
    }

    Set<Long> poolCells() {
        var cells = new HashSet<Long>();
        for (var p : pool) for (int y = bottoms.get(p); y <= datum; y++) cells.add(p.at(y).asLong());
        return Set.copyOf(cells);
    }

    void install(ServerLevel level, SkyforgeClusterStream stream) {
        var mask = new HashSet<BlockPos>();
        var edits = new LinkedHashMap<BlockPos, BlockState>();
        var plants = new HashSet<Long>();
        var floors = new HashMap<BlockPos, SkyforgeClusterGround>();
        var falls = new HashSet<BlockPos>();
        for (var p : heights.keySet()) {
            int y = heights.get(p), low = bottoms.get(p);
            boolean falling = low < y && route.contains(p) && grade(p) > (p.equals(route.getLast())
                    ? datum : heights.get(route.get(route.indexOf(p) + 1)));
            var floor = p.at(low - 1);
            floors.put(floor, SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(floor)).orElseThrow());
            var sediment = SkyforgeClusterLakeBed.sediment(survey.sediment(p.x, p.z), Blocks.CLAY, true);
            edits.put(floor, sediment.defaultBlockState());
            for (int h = low; h <= top(p); h++) {
                var q = p.at(h);
                if (h > y) {
                    edits.put(q, Blocks.AIR.defaultBlockState());
                    continue;
                }
                mask.add(q);
                if (falling && h > low) falls.add(q);
                edits.put(q, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, falls.contains(q) ? 8 : 0));
            }
            if (!falling && low < y) plants.add(p.at(low).asLong());
        }
        // Shape shoulders from the entire corridor, then check the final edit set.
        var channel = new HashSet<>(mask);
        channel.removeIf(p -> pool.contains(new Site(p.getX(), p.getZ())));
        var banks = SkyforgeClusterValley.plan(level, channel, survey, terrain, edits, datum);
        var margin = new HashSet<BlockPos>();
        for (var p : mask) {
            for (var d : Direction.Plane.HORIZONTAL) {
                var q = p.relative(d);
                if (mask.contains(q) || mask.contains(q.below()) || mask.contains(q.below(2))) continue;
                // The last fall opens directly above its three-block-lower landing.
                if (falls.contains(p) && pool.contains(new Site(q.getX(), q.getZ()))
                        && mask.contains(q.below(3))) continue;
                if (!terrain.barrier(q.getX(), q.getY(), q.getZ())
                        || (edits.containsKey(q) && edits.get(q).isAir()))
                    throw new IllegalStateException("Open Spine bank at " + q);
                if (survey.top(q.getX(), q.getZ()) == q.getY() && !edits.containsKey(q)) margin.add(q);
            }
        }
        for (var p : margin) {
            double patch = SkyforgeClusterLakeBed.patch(p);
            edits.put(p, (patch < -0.75 ? Blocks.STONE : patch > 0.8 ? Blocks.COARSE_DIRT
                    : Blocks.GRASS_BLOCK).defaultBlockState());
        }
        var keys = channel.stream()
                .mapToLong(BlockPos::asLong).toArray();
        stream.loadSpine(keys, datum, p -> true);
        stream.loadValley(banks.keySet().stream().mapToLong(BlockPos::asLong).toArray());
        var old = new LinkedHashMap<BlockPos, BlockState>();
        int reeds = 0;
        try {
            edits.forEach((p, state) -> write(level, p, state, old));
            new SkyforgeClusterAquatics(level, plants).planStream(survey)
                    .forEach((p, state) -> write(level, p, state, old));
            for (var p : margin.stream().sorted().toList()) {
                var cane = Blocks.SUGAR_CANE.defaultBlockState();
                if (SkyforgeClusterLakeBed.patch(p.offset(-9, 0, 4)) > 0.65
                        && level.isEmptyBlock(p.above()) && cane.canSurvive(level, p.above())) {
                    write(level, p.above(), cane, old);
                    reeds++;
                }
            }
        } catch (RuntimeException failure) {
            old.forEach((p, state) -> level.setBlock(p, state, FLAGS));
            throw failure;
        }
        floors.forEach((p, ground) -> ground.lowerBank(p));
        banks.forEach((p, ground) -> ground.lowerBank(p));
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("member3RouteLength", length(),
                "member3NativeColumns", heights.keySet().stream().filter(p -> !pool.contains(p)
                        && depth(p) > 0).count(),
                "member3ExactDepth", heights.keySet().stream().filter(p -> !pool.contains(p)
                        && channelDepth(p.x, p.z) == depth(p)).count(),
                "member3NativeSpine", route.stream().filter(p -> depth(p) > 0).count(),
                "member3PoolArea", area(), "member3Falls", falls.size(), "member3BankReeds", reeds,
                "member3Head", route.getFirst().at(heights.get(route.getFirst())).toShortString(),
                "member3Lip", route.getLast().at(heights.get(route.getLast())).toShortString()));
    }

    private static void write(ServerLevel level, BlockPos p, BlockState state, Map<BlockPos, BlockState> old) {
        var original = level.getBlockState(p);
        if (original.equals(state)) return;
        old.putIfAbsent(p, original);
        if (!level.setBlock(p, state, FLAGS))
            throw new IllegalStateException("Spine river write failed at " + p);
    }
}
