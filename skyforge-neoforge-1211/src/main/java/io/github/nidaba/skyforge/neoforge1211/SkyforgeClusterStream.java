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
    static final int SPINE_LIMIT = 8192;
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private Set<BlockPos> water = Set.of();
    private Set<BlockPos> valley = Set.of();

    long[] valleyKeys() { return valley.stream().mapToLong(BlockPos::asLong).sorted().toArray(); }

    void loadValley(long[] keys) {
        var floors = new HashSet<BlockPos>();
        for (long key : keys) {
            var p = BlockPos.of(key);
            if (!floors.add(p) || floors.size() > 11000 || water.contains(p)
                    || water.stream().noneMatch(q -> Math.abs(q.getX() - p.getX()) <= 8
                            && Math.abs(q.getZ() - p.getZ()) <= 8)) {
                throw new IllegalArgumentException("Invalid valley floor " + p);
            }
        }
        valley = Set.copyOf(floors);
    }

    boolean has(BlockPos p) { return water.contains(p); }
    void indexWater(it.unimi.dsi.fastutil.longs.LongSet index) {
        for (var p : water) index.add(p.asLong());
    }
    int size() { return water.size(); }
    long[] save() { return water.stream().mapToLong(BlockPos::asLong).sorted().toArray(); }

    void load(long[] keys, boolean west, int y) {
        load(keys, y, p -> {
            int x = p.getX() >> 4, z = p.getZ() >> 4;
            return west ? SkyforgeClusterLake.inForestWindow(x, z)
                    : x >= 23 && x <= 28 && z >= -4 && z <= 2;
        });
    }

    void load(long[] keys, int y, java.util.function.Predicate<BlockPos> admitted) {
        load(keys, y, admitted, 1024);
    }

    void loadSpine(long[] keys, int y, java.util.function.Predicate<BlockPos> admitted) {
        load(keys, y, admitted, SPINE_LIMIT);
    }

    private void load(long[] keys, int y, java.util.function.Predicate<BlockPos> admitted, int limit) {
        var mask = new HashSet<BlockPos>();
        for (long key : keys) {
            var p = BlockPos.of(key);
            if (!admitted.test(p) || p.getY() < y || p.getY() > y + 128 || !mask.add(p) || mask.size() > limit) {
                throw new IllegalArgumentException("Invalid saved feeder at " + p);
            }
        }
        water = Set.copyOf(mask);
    }

    void place(ServerLevel level, List<SkyforgeClusterWaterSurvey.Reach> route, int y,
            SkyforgeClusterWaterSurvey.Terrain terrain, SkyforgeClusterLake lake,
            SkyforgeClusterWaterSurvey survey, String member) {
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
        var pools = deepen(mask, edits, survey, terrain, lake, y);
        long nativeSpine = route.stream().filter(r -> survey.depth(r.x(), r.z()) > 0).count();
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(member + "NativeWidening", nativeExtras,
                member + "NativeSpine", nativeSpine,
                member + "RouteLength", route.size()));
        // Only a lip directly over the next water column may have an open face.
        for (var p : mask) {
            for (var d : Direction.Plane.HORIZONTAL) {
                var q = p.relative(d);
                if (mask.contains(q) || lake.contains(q) || mask.contains(q.below())
                        || mask.contains(q.below(2))) continue;
                if (!terrain.barrier(q.getX(), q.getY(), q.getZ())) return;
                boolean nativeBank = survey.depth(p.getX(), p.getZ()) > 0;
                boolean poolEdge = pools.contains(p.below().asLong()) || pools.contains(p.below(2).asLong());
                if (!edits.containsKey(q) && survey.top(q.getX(), q.getZ()) == q.getY()
                        && (nativeBank ? poolEdge || mask.contains(p.below())
                        : SkyforgeClusterLakeBed.patch(q.offset(3, 0, 5)) > 0.65)) {
                    var bank = level.getBlockState(q);
                    if (bank.is(Blocks.GRASS_BLOCK) || bank.is(Blocks.DIRT)) {
                        edits.put(q, (nativeBank && !poolEdge ? Blocks.STONE : Blocks.COARSE_DIRT).defaultBlockState());
                    }
                }
            }
        }
        // Incidental wet shoulders must not reshape a dry highland tributary.
        Map<BlockPos, SkyforgeClusterGround> banks = nativeSpine * 2 > route.size()
                ? SkyforgeClusterValley.plan(level, mask, survey, terrain, edits, y) : Map.of();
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
                    if (has(q) || (survey.depth(p.getX(), p.getZ()) > 0 && !level.getFluidState(p).isSource())) continue;
                    if (SkyforgeClusterLakeBed.patch(q.offset(-9, 0, 4)) < 0.92
                            || !terrain.barrier(q.getX(), q.getY(), q.getZ())) continue;
                    var cane = Blocks.SUGAR_CANE.defaultBlockState();
                    if (level.isEmptyBlock(q.above()) && cane.canSurvive(level, q.above())) {
                        old.putIfAbsent(q.above(), level.getBlockState(q.above()));
                        level.setBlock(q.above(), cane, FLAGS);
                    }
                }
            }
            if (!pools.isEmpty()) {
                var plants = new SkyforgeClusterAquatics(level, pools).planStream(survey);
                for (var entry : plants.entrySet()) {
                    if (!level.setBlock(entry.getKey(), entry.getValue(), FLAGS)) {
                        throw new IllegalStateException("Failed stream plant at " + entry.getKey());
                    }
                }
            }
        } catch (RuntimeException failure) {
            old.forEach((p, state) -> level.setBlock(p, state, FLAGS));
            water = Set.of();
            throw failure;
        }
        banks.forEach((p, ground) -> ground.lowerBank(p));
        valley = Set.copyOf(banks.keySet());
    }

    static int extraDepth(int nativeDepth, int neighbors, int aboveLake) {
        if (neighbors < 2 || nativeDepth < 2 || aboveLake <= 0) return 0;
        return Math.min(aboveLake, nativeDepth >= 4 && neighbors == 4 ? 2 : 1);
    }

    // Only deepen a supported, level interior. Freeze the original footprint so
    // the order of excavation cannot create new candidates or turn a fall into a pool.
    private static Set<Long> deepen(Set<BlockPos> mask, Map<BlockPos, BlockState> edits,
            SkyforgeClusterWaterSurvey survey, SkyforgeClusterWaterSurvey.Terrain terrain,
            SkyforgeClusterLake lake, int y) {
        var surface = Set.copyOf(mask);
        var pools = new HashSet<Long>();
        for (var p : surface.stream().sorted().toList()) {
            if (surface.contains(p.below()) || surface.contains(p.above())) continue;
            int x = p.getX(), z = p.getZ();
            int neighbors = 0;
            for (var d : Direction.Plane.HORIZONTAL) {
                var q = p.relative(d);
                if (surface.contains(q) && !surface.contains(q.above()) && !surface.contains(q.below())) neighbors++;
            }
            int depth = extraDepth(survey.depth(x, z), neighbors, p.getY() - y);
            int dug = 0;
            for (int i = 1; i <= depth && mask.size() < 1024; i++) {
                var cell = p.below(i);
                if (!sealed(cell, terrain, edits, lake)) break;
                mask.add(cell);
                edits.put(cell, Blocks.WATER.defaultBlockState());
                dug++;
            }
            if (dug == 0) continue;
            var floor = p.below(dug + 1);
            var fallback = neighbors == 4 ? Blocks.GRAVEL : Blocks.CLAY;
            edits.put(floor, SkyforgeClusterLakeBed.sediment(survey.sediment(x, z), fallback, true)
                    .defaultBlockState());
            pools.add(p.below(dug).asLong());
        }
        return pools;
    }

    private static boolean sealed(BlockPos p, SkyforgeClusterWaterSurvey.Terrain terrain,
            Map<BlockPos, BlockState> edits, SkyforgeClusterLake lake) {
        for (int i = 0; i <= 2; i++) {
            var q = p.below(i);
            if (lake.contains(q) || !terrain.barrier(q.getX(), q.getY(), q.getZ())) return false;
        }
        for (var d : Direction.Plane.HORIZONTAL) {
            var q = p.relative(d);
            if (edits.containsKey(q) && edits.get(q).isAir()) return false;
            if (!terrain.barrier(q.getX(), q.getY(), q.getZ())) return false;
        }
        return true;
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
        SkyforgeClusterValley.verify(level, valley, prefix);
        var queue = new ArrayDeque<BlockPos>();
        var reached = new HashSet<BlockPos>();
        var reeds = new HashSet<BlockPos>();
        BlockPos source = null, mouth = null, fall = null;
        int submerged = 0, plants = 0;
        long bedDigest = 0xcbf29ce484222325L;
        long digest = 0xcbf29ce484222325L;
        for (var p : water.stream().sorted().toList()) {
            var fluid = level.getFluidState(p);
            var state = level.getBlockState(p);
            if (!(state.is(Blocks.WATER) || state.is(Blocks.SEAGRASS)) || pool.contains(p.asLong())) {
                throw new IllegalStateException("Lost stream at " + p);
            }
            if (state.is(Blocks.SEAGRASS)) {
                if (!has(p.above()) || !state.canSurvive(level, p)) throw new IllegalStateException("Stranded plant " + p);
                plants++;
                bedDigest ^= p.asLong();
            }
            if (has(p.below())) {
                if (fluid.isSource()) {
                    if (!level.getFluidState(p.below()).isSource()) throw new IllegalStateException("Broken pool " + p);
                    submerged++;
                } else {
                    fall = p;
                }
            } else if (!fluid.isSource() || !solid(level, p.below()) || !solid(level, p.below(2))) {
                throw new IllegalStateException("Unsealed stream floor at " + p);
            } else {
                bedDigest = (bedDigest ^ p.asLong() ^ level.getBlockState(p.below()).getBlock()
                        .getDescriptionId().hashCode()) * 0x100000001b3L;
            }
            for (var d : Direction.Plane.HORIZONTAL) {
                var q = p.relative(d);
                if (pool.contains(q.asLong())) {
                    mouth = p;
                    if (reached.add(p)) queue.add(p);
                } else if (!has(q) && !has(q.below()) && !has(q.below(2))
                        && !pool.contains(q.below().asLong()) && !pool.contains(q.below(2).asLong())
                        && !(fluid.getType() == net.minecraft.world.level.material.Fluids.FLOWING_WATER
                                && pool.contains(q.below(3).asLong()))
                        && !solid(level, q)) {
                    throw new IllegalStateException("Unsealed stream bank at " + q);
                }
                if (level.getBlockState(q.above()).is(Blocks.SUGAR_CANE)) reeds.add(q.above());
            }
            source = p;
            digest = (digest ^ p.asLong()) * 0x100000001b3L;
        }
        // Reverse traversal may descend within a source pool, never down a fall.
        while (!queue.isEmpty()) {
            var p = queue.remove();
            for (var d : Direction.values()) {
                var q = p.relative(d);
                if (has(q) && (d != Direction.DOWN || (level.getFluidState(p).isSource()
                        && level.getFluidState(q).isSource())) && reached.add(q)) queue.add(q);
            }
        }
        if (mouth == null || fall == null || reached.size() != size()) {
            throw new IllegalStateException(prefix + " disconnected stream " + reached.size() + "/" + size());
        }
        lake.verifyPoolTick(level, mouth);
        lake.verifyFallingTick(level, fall);
        int columns = (int) water.stream().filter(p -> !has(p.below())).count();
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(prefix + "FeederColumns", columns,
                prefix + "FeederSubmerged", submerged, prefix + "FeederPlants", plants,
                prefix + "FeederBedDigest", Long.toUnsignedString(bedDigest),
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
