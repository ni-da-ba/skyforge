package io.github.nidaba.skyforge.neoforge1211;

import io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;

/** New worlds use the slope search. Keep the reviewed west geometry for legacy saves only. */
final class SkyforgeClusterEntrance {
    static final BlockPos MOUTH = new BlockPos(344, 264, -5);
    static final BlockPos JOIN = new BlockPos(370, 225, -29);
    static final BlockPos FAR = new BlockPos(381, 230, -41);
    private Set<BlockPos> clearance = Set.of();
    private BlockPos mouth;
    private BlockPos join;
    private BlockPos far;
    private Set<BlockPos> cuts = Set.of();

    private static List<BlockPos> spine() {
        var line = new ArrayList<BlockPos>();
        var p = MOUTH;
        line.add(p);
        // Follow the hillside before turning toward the low end of the passage.
        for (int[] corner : new int[][]{{353,-5}, {353,-13}, {359,-13}, {359,-18},
                {364,-18}, {364,-25}, {369,-25}, {369,-28}, {370,-28}}) {
            while (p.getX() != corner[0] || p.getZ() != corner[1]) {
                int step = line.size();
                int y = MOUTH.getY() - Math.clamp((step - 2) * 39 / 47, 0, 39);
                p = new BlockPos(p.getX() + Integer.signum(corner[0] - p.getX()), y,
                        p.getZ() + Integer.signum(corner[1] - p.getZ()));
                line.add(p);
            }
        }
        return line;
    }

    static Set<BlockPos> shape() {
        var line = spine();
        var air = new LinkedHashSet<BlockPos>();
        var center = new HashSet<BlockPos>();
        for (var p : line) center.add(new BlockPos(p.getX(), 0, p.getZ()));
        for (int i = 0; i < line.size(); i++) {
            var p = line.get(i);
            int height = i < 6 ? 5 : 3 + (i / 4 % 2);
            for (int y = 0; y < height; y++) air.add(p.above(y));
            if (i >= line.size() - 5) continue;
            for (var d : Direction.Plane.HORIZONTAL) {
                var side = p.relative(d);
                if (side.getX() < MOUTH.getX() || center.contains(new BlockPos(side.getX(), 0, side.getZ()))) continue;
                int width = (i < 7 || (i + d.ordinal()) % 7 == 0) ? 2 : 1;
                for (int r = 1; r <= width; r++) {
                    var q = p.relative(d, r);
                    if (q.getX() < MOUTH.getX() || (q.getX() == 344 && q.getZ() < -5)
                            || (q.getX() == 345 && q.getZ() < -6)
                            || center.contains(new BlockPos(q.getX(), 0, q.getZ()))) break;
                    for (int y = 0; y < height - r; y++) air.add(q.above(y));
                }
            }
        }
        return Set.copyOf(air);
    }

    private boolean apron(BlockPos p) {
        return Math.abs(p.getX() - mouth.getX()) <= 8 && Math.abs(p.getZ() - mouth.getZ()) <= 8
                && p.getY() >= mouth.getY() - 4;
    }

    private static boolean solid(ServerLevel level, BlockPos p) {
        var s = level.getBlockState(p);
        return s.getFluidState().isEmpty() && s.isCollisionShapeFullBlock(level, p);
    }

    boolean tryCandidate(ServerLevel level, SkyIslandWorldVolumeId owner, Set<BlockPos> nativeAir,
            SkyforgeClusterSlopeSearch.Candidate c, Set<BlockPos> air) {
        mouth = c.mouth();
        join = c.join();
        far = c.far();
        clearance = air;
        if (inspect(level, owner, nativeAir) != null) return true;
        clearance = Set.of();
        mouth = join = far = null;
        return false;
    }

    Set<BlockPos> plan(ServerLevel level, SkyIslandWorldVolumeId owner, Set<BlockPos> nativeAir) {
        if (mouth == null) return Set.of();
        var accepted = inspect(level, owner, nativeAir);
        if (accepted == null) throw new IllegalStateException("Slope changed before entrance commit");
        cuts = Set.copyOf(accepted);
        return cuts;
    }

    private Set<BlockPos> inspect(ServerLevel level, SkyIslandWorldVolumeId owner, Set<BlockPos> nativeAir) {
        if (!level.getBlockState(mouth).isAir() || !level.canSeeSky(mouth)) return null;
        var carve = new LinkedHashSet<BlockPos>();
        var checked = new HashSet<BlockPos>();
        for (var p : clearance) {
            if (!clearance.contains(p.below()) && !nativeAir.contains(p.below()) && !solid(level, p.below())) {
                return null;
            }
            if (!SkyforgeClusterCave.buffered(p, q -> {
                if (!checked.add(q)) return true;
                var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(q)).orElseThrow();
                return ground.owns(owner, q) ? solid(level, q) : apron(q) && level.getBlockState(q).isAir()
                        && solid(level, new BlockPos(q.getX(), mouth.getY() - 9, q.getZ()))
                        && ground.firstFree(owner, q.getX(), q.getZ(), level.getMinBuildHeight(), level.getHeight())
                                .orElse(Integer.MAX_VALUE) <= q.getY();
            })) return null;
            if (level.getBlockState(p).isAir() || nativeAir.contains(p)) continue;
            var s = level.getBlockState(p);
            if (!(s.is(Blocks.STONE) || s.is(Blocks.DIRT) || s.is(Blocks.GRASS_BLOCK)
                    || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.GRAVEL) || s.is(Blocks.ANDESITE))
                    || SkyforgeNeoForge1211SurfaceStage.isSolidOwnedByOtherVolume(
                            owner, p.getX(), p.getY(), p.getZ()).orElse(true)) {
                return null;
            }
            carve.add(p);
        }
        for (var p : carve) {
            if (!clearance.contains(p.above()) && level.getBlockState(p.above()).getBlock() instanceof FallingBlock) {
                return null;
            }
        }
        if (carve.isEmpty() || carve.size() > 768 || checkRoute(nativeAir) < 1) return null;
        return carve;
    }

    int walkTo(Set<BlockPos> air, Set<BlockPos> water, BlockPos target) {
        var all = new HashSet<>(air);
        all.addAll(clearance);
        return SkyforgeClusterCaveRoute.distance(all, water, mouth, target);
    }

    BlockPos bank(Set<BlockPos> passage, Set<BlockPos> water) {
        if (cuts.isEmpty() || water.isEmpty()) return null;
        for (var p : water) {
            if (!SkyforgeClusterCave.buffered(p, q -> !clearance.contains(q))) return null;
        }
        return SkyforgeClusterCavePool.banks(passage, water).stream()
                .sorted(java.util.Comparator.comparingInt((BlockPos p) -> p.distManhattan(far))
                        .thenComparingLong(BlockPos::asLong))
                .filter(p -> SkyforgeClusterCaveRoute.distance(passage, water, join, p) > 0)
                .findFirst().orElse(null);
    }

    boolean admitsExtension(Set<BlockPos> first, Set<BlockPos> extra) {
        for (var p : extra) {
            if (clearance.contains(p) || clearance.contains(p.above())) return false;
        }
        var all = new HashSet<>(first);
        all.addAll(extra);
        return checkRoute(all) > 0;
    }

    private int checkRoute(Set<BlockPos> nativeAir) {
        var all = new HashSet<>(nativeAir);
        all.addAll(clearance);
        int steps = SkyforgeClusterCaveRoute.distance(all, mouth, far);
        if (steps < 1 || SkyforgeClusterCaveRoute.distance(all, mouth, join) < 1) return -1;
        return steps;
    }

    boolean protects(BlockPos p) {
        return !cuts.isEmpty() && (clearance.contains(p) || clearance.contains(p.above()));
    }

    boolean cut(BlockPos p) {
        return cuts.contains(p);
    }

    long[] saved() {
        return cuts.stream().mapToLong(BlockPos::asLong).sorted().toArray();
    }

    void saveShape(net.minecraft.nbt.CompoundTag tag) {
        if (cuts.isEmpty()) return;
        tag.putLongArray("slopeEnds", new long[]{mouth.asLong(), join.asLong(), far.asLong()});
        tag.putLongArray("slopeClearance", clearance.stream().mapToLong(BlockPos::asLong).sorted().toArray());
    }

    void loadShape(net.minecraft.nbt.CompoundTag tag) {
        long[] ends = tag.getLongArray("slopeEnds");
        if (ends.length == 0) {
            mouth = MOUTH;
            join = JOIN;
            far = FAR;
            clearance = shape();
        } else {
            if (ends.length != 3) throw new IllegalStateException("Invalid slope endpoints");
            mouth = BlockPos.of(ends[0]);
            join = BlockPos.of(ends[1]);
            far = BlockPos.of(ends[2]);
            var restored = new HashSet<BlockPos>();
            for (long key : tag.getLongArray("slopeClearance")) restored.add(BlockPos.of(key));
            if (!restored.contains(mouth)) throw new IllegalStateException("Missing slope mouth");
            clearance = Set.copyOf(restored);
        }
        restore(tag.getLongArray("westEntrance"));
    }

    void restore(long[] saved) {
        var restored = new HashSet<BlockPos>();
        for (long key : saved) restored.add(BlockPos.of(key));
        if (!clearance.containsAll(restored)) throw new IllegalStateException("Invalid entrance mask");
        cuts = Set.copyOf(restored);
    }

    void verify(ServerLevel level, Set<BlockPos> nativeAir, Set<BlockPos> water) {
        if (cuts.isEmpty() || !level.canSeeSky(mouth)) throw new IllegalStateException("Missing daylight entrance");
        var seen = new HashSet<BlockPos>();
        long digest = 0xcbf29ce484222325L;
        for (long key : saved()) digest = (digest ^ key) * 0x100000001b3L;
        for (var p : clearance) {
            if (!level.getBlockState(p).isAir() || (cut(p) && !level.getBlockState(p).is(Blocks.CAVE_AIR))
                    || (!clearance.contains(p.below()) && !nativeAir.contains(p.below()) && !solid(level, p.below()))) {
                throw new IllegalStateException("Blocked or unsupported entrance at " + p
                        + " state=" + level.getBlockState(p) + " floor=" + level.getBlockState(p.below()));
            }
            if (!SkyforgeClusterCave.buffered(p, q -> !seen.add(q) || clearance.contains(q)
                    || nativeAir.contains(q) || solid(level, q)
                    || (apron(q) && level.getFluidState(q).isEmpty()
                            && solid(level, new BlockPos(q.getX(), mouth.getY() - 9, q.getZ()))))) {
                throw new IllegalStateException("Entrance shell changed near " + p);
            }
        }
        var destination = water.isEmpty() ? far : bank(nativeAir, water);
        if (destination == null || walkTo(nativeAir, water, join) < 1) {
            throw new IllegalStateException("Lost entrance or dry bank");
        }
        int steps = walkTo(nativeAir, water, destination);
        if (steps < 1) throw new IllegalStateException("Lost entrance route");
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("caveEntrance", mouth.toShortString(),
                "caveJoin", join.toShortString(), "caveDestination", destination.toShortString(),
                "caveEntranceCells", cuts.size(), "caveEntranceDigest", Long.toUnsignedString(digest),
                "caveEntranceSteps", steps));
    }
}
