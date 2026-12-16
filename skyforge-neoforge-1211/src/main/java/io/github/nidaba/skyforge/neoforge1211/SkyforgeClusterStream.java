package io.github.nidaba.skyforge.neoforge1211;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

/** A contained surface brook with authored falling steps under the cluster fluid fence. */
final class SkyforgeClusterStream {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private Set<BlockPos> water = Set.of();

    boolean has(BlockPos p) { return water.contains(p); }
    int size() { return water.size(); }
    long[] save() { return water.stream().mapToLong(BlockPos::asLong).sorted().toArray(); }

    void load(long[] keys, boolean west, int y) {
        var mask = new HashSet<BlockPos>();
        for (long key : keys) {
            var p = BlockPos.of(key);
            int x = p.getX() >> 4, z = p.getZ() >> 4;
            boolean inside = west ? SkyforgeClusterLake.inForestWindow(x, z)
                    : x >= 23 && x <= 28 && z >= -4 && z <= 2;
            if (!inside || p.getY() < y || p.getY() > y + 128 || !mask.add(p) || mask.size() > 1024) {
                throw new IllegalArgumentException("Invalid saved feeder at " + p);
            }
        }
        water = Set.copyOf(mask);
    }

    void place(ServerLevel level, List<SkyforgeClusterWaterSurvey.Reach> route, int y,
            SkyforgeClusterWaterSurvey.Terrain terrain, SkyforgeClusterLake lake,
            SkyforgeClusterWaterSurvey survey) {
        if (route.isEmpty() || route.size() > 256 || route.getFirst().surface() > y + 128) return;
        var mask = new HashSet<BlockPos>();
        var edits = new LinkedHashMap<BlockPos, BlockState>();
        int bottom = y;
        for (var r : route.reversed()) {
            var bed = new BlockPos(r.x(), bottom - 1, r.z());
            var base = r.surface() > bottom ? Blocks.STONE
                    : SkyforgeClusterLakeBed.patch(bed) < -0.4 ? Blocks.DIRT : Blocks.CLAY;
            edits.put(bed, SkyforgeClusterLakeBed.sediment(survey.sediment(r.x(), r.z()), base, true)
                    .defaultBlockState());
            for (int h = bottom; h <= r.floor(); h++) {
                var p = new BlockPos(r.x(), h, r.z());
                if (lake.contains(p)) return;
                if (h > r.surface()) {
                    edits.put(p, Blocks.AIR.defaultBlockState());
                } else {
                    mask.add(p);
                    edits.put(p, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL,
                            h > bottom ? 8 : 0));
                }
            }
            bottom = r.surface();
        }
        // Expand low-gradient reaches into intact shoulders. Preserve the centre
        // line and the drop geometry, including vertical clearance at each lip.
        var spine = Set.copyOf(mask);
        var edge = spine;
        int nativeExtras = 0;
        for (int distance = 1; distance <= 3 && !edge.isEmpty(); distance++) {
          var expanded = new HashSet<BlockPos>();
          for (var p : edge.stream().sorted().toList()) {
            if (spine.contains(p.above()) || spine.contains(p.below())) continue;
            for (var d : Direction.Plane.HORIZONTAL) {
                var q = p.relative(d);
                int depth = survey.depth(q.getX(), q.getZ());
                boolean nativeReach = depth >= distance && survey.depth(p.getX(), p.getZ()) > 0;
                if (mask.size() >= 1024 || edits.containsKey(q) || edits.containsKey(q.above())
                        || edits.containsKey(q.below()) || lake.contains(q)
                        || (!nativeReach && (distance > 1 || SkyforgeClusterLakeBed.patch(q) < -0.65))) continue;
                if (!shelf(q, survey, terrain, edits, lake)) continue;
                if (nativeReach && (distance > 1 || SkyforgeClusterLakeBed.patch(q) < -0.65)) nativeExtras++;
                if (nativeReach) expanded.add(q);
                mask.add(q);
                edits.put(q, Blocks.WATER.defaultBlockState());
                if (survey.top(q.getX(), q.getZ()) > q.getY()) edits.put(q.above(), Blocks.AIR.defaultBlockState());
                var soil = SkyforgeClusterLakeBed.patch(q) > 0.8 ? Blocks.CLAY : Blocks.DIRT;
                edits.put(q.below(), SkyforgeClusterLakeBed.sediment(survey.sediment(q.getX(), q.getZ()),
                        soil, true).defaultBlockState());
            }
          }
          edge = expanded;
        }
        String member = route.getFirst().x() < 0 ? "forest" : "shrubland";
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(member + "NativeWidening", nativeExtras,
                member + "NativeSpine", route.stream().filter(r -> survey.depth(r.x(), r.z()) > 0).count(),
                member + "RouteLength", route.size()));
        // Only a lip directly over the next water column may have an open face.
        for (var p : mask) {
            for (var d : Direction.Plane.HORIZONTAL) {
                var q = p.relative(d);
                if (mask.contains(q) || lake.contains(q) || mask.contains(q.below())
                        || mask.contains(q.below(2))) continue;
                if (!terrain.barrier(q.getX(), q.getY(), q.getZ())) return;
                if (!edits.containsKey(q) && survey.top(q.getX(), q.getZ()) == q.getY()
                        && SkyforgeClusterLakeBed.patch(q.offset(3, 0, 5)) > 0.65) {
                    var bank = level.getBlockState(q);
                    if (bank.is(Blocks.GRASS_BLOCK) || bank.is(Blocks.DIRT)) {
                        edits.put(q, Blocks.COARSE_DIRT.defaultBlockState());
                    }
                }
            }
        }
        var old = new LinkedHashMap<BlockPos, BlockState>();
        water = Set.copyOf(mask);
        try {
            edits.forEach((p, state) -> {
                var previous = level.getBlockState(p);
                if (state.equals(previous)) return;
                old.put(p, previous);
                if (!level.setBlock(p, state, FLAGS)) throw new IllegalStateException("Stream write at " + p);
            });
            for (var p : mask.stream().sorted().toList()) {
                if (has(p.above())) continue;
                for (var d : Direction.Plane.HORIZONTAL) {
                    var q = p.relative(d);
                    if (SkyforgeClusterLakeBed.patch(q.offset(-9, 0, 4)) < 0.92
                            || !terrain.barrier(q.getX(), q.getY(), q.getZ())) continue;
                    var cane = Blocks.SUGAR_CANE.defaultBlockState();
                    if (level.isEmptyBlock(q.above()) && cane.canSurvive(level, q.above())) {
                        old.putIfAbsent(q.above(), level.getBlockState(q.above()));
                        level.setBlock(q.above(), cane, FLAGS);
                    }
                }
            }
        } catch (RuntimeException failure) {
            old.forEach((p, state) -> level.setBlock(p, state, FLAGS));
            water = Set.of();
            throw failure;
        }
    }

    private static boolean shelf(BlockPos q, SkyforgeClusterWaterSurvey survey,
            SkyforgeClusterWaterSurvey.Terrain terrain, Map<BlockPos, BlockState> edits, SkyforgeClusterLake lake) {
        int x = q.getX(), y = q.getY(), z = q.getZ();
        int top = survey.top(x, z);
        if (top < y || top > y + 1 || !terrain.empty(x, top + 1, z)) return false;
        for (int h = y - 2; h <= top; h++) {
            if (!terrain.barrier(x, h, z)) return false;
        }
        for (var d : Direction.Plane.HORIZONTAL) {
            var side = q.relative(d);
            if (lake.contains(side)) continue;
            var planned = edits.get(side);
            if (planned != null && planned.isAir()) return false;
            if (!terrain.barrier(side.getX(), y, side.getZ())) return false;
        }
        return true;
    }

    void verify(ServerLevel level, SkyforgeClusterLake lake, Set<Long> pool, int y, String prefix) {
        var queue = new ArrayDeque<BlockPos>();
        var reached = new HashSet<BlockPos>();
        var reeds = new HashSet<BlockPos>();
        BlockPos source = null, mouth = null, fall = null;
        long digest = 0xcbf29ce484222325L;
        for (var p : water.stream().sorted().toList()) {
            var fluid = level.getFluidState(p);
            if (!level.getBlockState(p).is(Blocks.WATER) || pool.contains(p.asLong())) {
                throw new IllegalStateException("Lost stream at " + p);
            }
            if (has(p.below())) {
                if (fluid.isSource()) throw new IllegalStateException("Static drop at " + p);
                fall = p;
            } else if (!fluid.isSource() || !solid(level, p.below()) || !solid(level, p.below(2))) {
                throw new IllegalStateException("Unsealed stream floor at " + p);
            }
            for (var d : Direction.Plane.HORIZONTAL) {
                var q = p.relative(d);
                if (pool.contains(q.asLong())) {
                    mouth = p;
                    if (reached.add(p)) queue.add(p);
                } else if (!has(q) && !has(q.below()) && !has(q.below(2)) && !solid(level, q)) {
                    throw new IllegalStateException("Unsealed stream bank at " + q);
                }
                if (level.getBlockState(q.above()).is(Blocks.SUGAR_CANE)) reeds.add(q.above());
            }
            source = p;
            digest = (digest ^ p.asLong()) * 0x100000001b3L;
        }
        while (!queue.isEmpty()) {
            var p = queue.remove();
            for (var d : Direction.values()) {
                var q = p.relative(d);
                if (d != Direction.DOWN && has(q) && reached.add(q)) queue.add(q);
            }
        }
        if (mouth == null || fall == null || reached.size() != size()) {
            throw new IllegalStateException(prefix + " disconnected stream " + reached.size() + "/" + size());
        }
        lake.verifyPoolTick(level, mouth);
        lake.verifyFallingTick(level, fall);
        int columns = (int) water.stream().filter(p -> !has(p.below())).count();
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(prefix + "FeederColumns", columns,
                prefix + "FeederCells", size(),
                prefix + "FeederDrop", source.getY() - y, prefix + "FeederSource", source.toShortString(),
                prefix + "FeederMouth", mouth.toShortString(), prefix + "FeederReeds", reeds.size(),
                prefix + "FeederDigest", Long.toUnsignedString(digest)));
    }

    private static boolean solid(ServerLevel level, BlockPos p) {
        var state = level.getBlockState(p);
        return state.getFluidState().isEmpty() && state.isCollisionShapeFullBlock(level, p);
    }
}
