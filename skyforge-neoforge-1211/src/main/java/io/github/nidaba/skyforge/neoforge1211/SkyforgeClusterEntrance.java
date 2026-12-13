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

/** A single surveyed west-slope connection. No new carving authority outside the review fixture. */
final class SkyforgeClusterEntrance {
    static final BlockPos MOUTH = new BlockPos(344, 264, -5);
    static final BlockPos JOIN = new BlockPos(370, 225, -29);
    static final BlockPos FAR = new BlockPos(381, 230, -41);
    private final Set<BlockPos> clearance = shape();
    private Set<BlockPos> cuts = Set.of();

    private static List<BlockPos> spine() {
        var line = new ArrayList<BlockPos>();
        var p = MOUTH;
        line.add(p);
        // Follow the hillside before turning toward the low end of the passage.
        for (int[] corner : new int[][]{{353,-5}, {353,-13}, {359,-13}, {359,-18},
                {364,-18}, {364,-25}, {367,-25}, {367,-29}, {369,-29}}) {
            while (p.getX() != corner[0] || p.getZ() != corner[1]) {
                int step = line.size();
                int y = MOUTH.getY() - Math.clamp((step - 2) * 39 / 46, 0, 39);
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
            if (i >= line.size() - 2) continue;
            for (var d : Direction.Plane.HORIZONTAL) {
                var side = p.relative(d);
                if (side.getX() < MOUTH.getX() || center.contains(new BlockPos(side.getX(), 0, side.getZ()))) continue;
                int width = (i < 7 || (i + d.ordinal()) % 7 == 0) ? 2 : 1;
                for (int r = 1; r <= width; r++) {
                    var q = p.relative(d, r);
                    if (q.getX() < MOUTH.getX() || (q.getX() == 344 && q.getZ() < -6)
                            || center.contains(new BlockPos(q.getX(), 0, q.getZ()))) break;
                    for (int y = 0; y < height - r; y++) air.add(q.above(y));
                }
            }
        }
        return Set.copyOf(air);
    }

    static boolean apron(BlockPos p) {
        return p.getX() >= 341 && p.getX() <= 352 && p.getZ() >= -10 && p.getZ() <= 0 && p.getY() >= 261;
    }

    private static boolean solid(ServerLevel level, BlockPos p) {
        var s = level.getBlockState(p);
        return s.getFluidState().isEmpty() && s.isCollisionShapeFullBlock(level, p);
    }

    Set<BlockPos> plan(ServerLevel level, SkyIslandWorldVolumeId owner, Set<BlockPos> nativeAir) {
        var carve = new LinkedHashSet<BlockPos>();
        var checked = new HashSet<BlockPos>();
        var unsafe = new java.util.TreeSet<BlockPos>();
        var materials = new HashSet<String>();
        for (var p : clearance) {
            if (!SkyforgeClusterCave.buffered(p, q -> {
                if (!checked.add(q)) return true;
                var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(q)).orElseThrow();
                boolean valid = ground.owns(owner, q) ? solid(level, q) : apron(q) && level.getBlockState(q).isAir()
                        && ground.firstFree(owner, q.getX(), q.getZ(), level.getMinBuildHeight(), level.getHeight())
                                .orElse(Integer.MAX_VALUE) <= q.getY();
                if (!valid) unsafe.add(q);
                return true;
            })) throw new IllegalStateException("Unsafe entrance shell near " + p);
            if (level.getBlockState(p).isAir() || nativeAir.contains(p)) continue;
            var s = level.getBlockState(p);
            if (!(s.is(Blocks.STONE) || s.is(Blocks.DIRT) || s.is(Blocks.GRASS_BLOCK)
                    || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.GRAVEL) || s.is(Blocks.ANDESITE))
                    || SkyforgeNeoForge1211SurfaceStage.isSolidOwnedByOtherVolume(
                            owner, p.getX(), p.getY(), p.getZ()).orElse(true)) {
                materials.add(s.toString());
            }
            carve.add(p);
        }
        if (!unsafe.isEmpty() || !materials.isEmpty()) {
            var depths = new StringBuilder();
            for (int z = -40; z <= -4; z++) {
                for (int x = 344; x <= 381; x++) {
                    var g = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(x >> 4, z >> 4)).orElseThrow();
                    int y = 246;
                    while (y >= 200 && g.owns(owner, new BlockPos(x,y,z))) y--;
                    depths.append(String.format("%02x", y + 1));
                }
            }
            throw new IllegalStateException("West slope rejected: unsafe=" + unsafe.size()
                    + ", first=" + unsafe.stream().limit(4).toList() + ", last=" + (unsafe.isEmpty() ? null : unsafe.last())
                    + ", materials=" + materials + ", depths=" + depths);
        }
        for (var p : carve) {
            if (!clearance.contains(p.above()) && level.getBlockState(p.above()).getBlock() instanceof FallingBlock) {
                throw new IllegalStateException("Unstable ceiling at " + p);
            }
        }
        if (carve.isEmpty() || carve.size() > 768) throw new IllegalStateException("Invalid entrance size");
        checkRoute(nativeAir);
        cuts = Set.copyOf(carve);
        return cuts;
    }

    private int checkRoute(Set<BlockPos> nativeAir) {
        var all = new HashSet<>(nativeAir);
        all.addAll(clearance);
        int steps = SkyforgeClusterCaveRoute.distance(all, MOUTH, FAR);
        if (steps < 1 || SkyforgeClusterCaveRoute.distance(all, MOUTH, JOIN) < 1) {
            throw new IllegalStateException("No reversible route from west slope to Basin passage");
        }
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

    void restore(long[] saved) {
        var restored = new HashSet<BlockPos>();
        for (long key : saved) restored.add(BlockPos.of(key));
        if (!clearance.containsAll(restored)) throw new IllegalStateException("Invalid entrance mask");
        cuts = Set.copyOf(restored);
    }

    void verify(ServerLevel level, Set<BlockPos> nativeAir) {
        if (cuts.isEmpty() || !level.canSeeSky(MOUTH)) throw new IllegalStateException("Missing daylight entrance");
        var seen = new HashSet<BlockPos>();
        long digest = 0xcbf29ce484222325L;
        for (long key : saved()) digest = (digest ^ key) * 0x100000001b3L;
        for (var p : clearance) {
            if (!level.getBlockState(p).isAir() || (cut(p) && !level.getBlockState(p).is(Blocks.CAVE_AIR))
                    || (!clearance.contains(p.below()) && !nativeAir.contains(p.below()) && !solid(level, p.below()))) {
                throw new IllegalStateException("Blocked or unsupported entrance at " + p);
            }
            if (!SkyforgeClusterCave.buffered(p, q -> !seen.add(q) || clearance.contains(q)
                    || nativeAir.contains(q) || solid(level, q)
                    || (apron(q) && level.getFluidState(q).isEmpty()
                            && solid(level, new BlockPos(q.getX(), 255, q.getZ()))))) {
                throw new IllegalStateException("Entrance shell changed near " + p);
            }
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("caveEntrance", MOUTH.toShortString(),
                "caveEntranceCells", cuts.size(), "caveEntranceDigest", Long.toUnsignedString(digest),
                "caveEntranceSteps", checkRoute(nativeAir)));
    }
}
