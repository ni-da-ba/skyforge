package io.github.nidaba.skyforge.neoforge1211;

import io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.PriorityQueue;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** Read-only candidate search over the already loaded Basin survey. No waypoint or fallback dig. */
final class SkyforgeClusterSlopeSearch {
    record Candidate(BlockPos mouth, BlockPos join, BlockPos far, Direction inward, int score) {}
    private static final Comparator<Candidate> ORDER = Comparator.comparingInt(Candidate::score)
            .thenComparingLong(c -> c.mouth.asLong()).thenComparingLong(c -> c.join.asLong());
    private final PriorityQueue<Candidate> options = new PriorityQueue<>(ORDER);
    private final SkyforgeClusterCaveRoute route;
    private final Set<BlockPos> nativeAir;
    private final Set<BlockPos> pocket;
    private int scan;
    private int tried;
    private Candidate chosen;
    private int alternateChecks;
    private int candidateCount;
    private final java.util.ArrayDeque<Candidate> retry = new java.util.ArrayDeque<>();
    private boolean narrow;

    private Candidate next() {
        if (!options.isEmpty()) {
            var c = options.remove();
            retry.add(c);
            return c;
        }
        narrow = true;
        return retry.poll();
    }
    private static final int SIDE = 96;
    private final int minX;
    private final int minZ;

    SkyforgeClusterSlopeSearch(SkyforgeClusterCaveRoute route, Set<BlockPos> passage, Set<BlockPos> pocket,
            int minX, int minZ) {
        this.route = route;
        this.pocket = pocket;
        nativeAir = new HashSet<>(passage);
        nativeAir.addAll(pocket);
        this.minX = minX;
        this.minZ = minZ;
    }

    interface Surface {
        int height(int x, int z);
    }

    static Candidate candidate(Surface surface, BlockPos mouth, BlockPos join, BlockPos far) {
        int dx = join.getX() - mouth.getX();
        int dz = join.getZ() - mouth.getZ();
        int length = Math.abs(dx) + Math.abs(dz);
        int drop = mouth.getY() - join.getY();
        if (drop < 6 || length < drop + 8 || length > 66 || length > drop * 2) return null;
        var inward = Math.abs(dx) >= Math.abs(dz)
                ? (dx > 0 ? Direction.EAST : Direction.WEST)
                : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
        var hill = mouth.relative(inward, 4);
        var outside = mouth.relative(inward.getOpposite());
        int rise = surface.height(hill.getX(), hill.getZ()) - mouth.getY();
        if (rise < 3 || Math.abs(surface.height(outside.getX(), outside.getZ()) - mouth.getY()) > 1) return null;
        return new Candidate(mouth, join, far, inward, Math.abs(length * 2 - drop * 3) + drop - Math.min(8, rise));
    }

    boolean found() {
        return chosen != null;
    }

    boolean advance(ServerLevel level, SkyIslandWorldVolumeId owner, SkyforgeClusterLake lake,
            SkyforgeClusterEntrance entrance, boolean allowFallback) {
        Surface surface = (x, z) -> SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(x >> 4, z >> 4))
                .orElseThrow().firstFree(owner, x, z, level.getMinBuildHeight(), level.getHeight())
                .orElse(level.getMinBuildHeight());
        if (scan < SIDE * SIDE) {
            int stop = Math.min(scan + 512, SIDE * SIDE);
            for (; scan < stop; scan++) {
                int x = scan % SIDE, z = scan / SIDE;
                if (x < 6 || z < 6 || x >= SIDE - 6 || z >= SIDE - 6) continue;
                x += minX;
                z += minZ;
                int y = surface.height(x, z);
                if (y <= SkyforgeClusterLake.Y + 1 || lake.contains(new BlockPos(x, SkyforgeClusterLake.Y, z))) continue;
                var mouth = new BlockPos(x, y, z);
                var a = candidate(surface, mouth, route.start(), route.end());
                var b = candidate(surface, mouth, route.end(), route.start());
                if (a != null) options.add(a);
                if (b != null) options.add(b);
            }
            candidateCount = options.size();
            return false;
        }
        // On the acceptance server only, exclude the selected hillside and inspect
        // the remaining survey without altering the live entrance or carving twice.
        if (chosen != null) {
            Candidate alternative;
            do {
                alternative = next();
            } while (alternative != null && nearby(chosen.mouth(), alternative.mouth()));
            if (alternative == null || alternateChecks >= 256) {
                SkyforgeAutomatedAcceptanceHarness.record(java.util.Map.of(
                        "slopeAlternateChecks", alternateChecks, "slopeAlternate", "none"));
                return true;
            }
            alternateChecks++;
            if (!qualifies(level, owner, new SkyforgeClusterEntrance(), alternative)) return false;
            SkyforgeAutomatedAcceptanceHarness.record(java.util.Map.of(
                    "slopeAlternateChecks", alternateChecks, "slopeAlternate", alternative.mouth().toShortString(),
                    "slopeAlternateNarrow", narrow));
            return true;
        }
        if (tried == 128) options.clear();
        var option = next();
        if (option == null) {
            if (allowFallback) return true;
            if (SkyforgeAutomatedAcceptanceHarness.serverMode()) {
                throw new IllegalStateException("No qualified Basin slope after " + tried + " candidates");
            }
            return true;
        }
        tried++;
        if (!qualifies(level, owner, entrance, option)) return false;
        chosen = option;
        if (!SkyforgeAutomatedAcceptanceHarness.serverMode()) return true;
        SkyforgeAutomatedAcceptanceHarness.record(java.util.Map.of("slopeTried", tried,
                "slopeCandidates", candidateCount, "slopeNarrow", narrow, "slopeInward", option.inward()));
        return false;
    }

    static boolean nearby(BlockPos first, BlockPos second) {
        return Math.abs(first.getX() - second.getX()) < 16 && Math.abs(first.getZ() - second.getZ()) < 16;
    }

    private boolean qualifies(ServerLevel level, SkyIslandWorldVolumeId owner, SkyforgeClusterEntrance entrance,
            Candidate option) {
        var clearance = shape(option, narrow);
        for (var p : clearance) {
            if (!SkyforgeClusterCave.buffered(p, q -> !pocket.contains(q))) return false;
        }
        return entrance.tryCandidate(level, owner, nativeAir, option, clearance);
    }

    static Set<BlockPos> shape(Candidate c) {
        return shape(c, false);
    }

    static Set<BlockPos> shape(Candidate c, boolean narrow) {
        var line = new ArrayList<BlockPos>();
        int dx = Math.abs(c.join.getX() - c.mouth.getX());
        int dz = Math.abs(c.join.getZ() - c.mouth.getZ());
        int length = dx + dz;
        int drop = c.mouth.getY() - c.join.getY();
        var p = c.mouth;
        // Short runs of like direction give bends without a diagonal sawtooth.
        for (int i = 0; i < length;) {
            int rx = c.join.getX() - p.getX(), rz = c.join.getZ() - p.getZ();
            boolean alongX = i == 0 ? c.inward.getStepX() != 0 :
                    rz == 0 || (rx != 0 && Math.abs(rx) * dz >= Math.abs(rz) * dx);
            int run = Math.min(Math.abs(alongX ? rx : rz), narrow ? 4
                    : 4 + Math.floorMod(p.getX() * 17 + p.getZ(), 5));
            for (int k = 0; k < run; k++, i++) {
                int descent = narrow ? Math.max(0, i - (length - drop - 1))
                        : Math.clamp((i - 2) * drop / (length - 3), 0, drop);
                int y = c.mouth.getY() - descent;
                line.add(new BlockPos(p.getX(), y, p.getZ()));
                p = p.offset(alongX ? Integer.signum(rx) : 0, 0, alongX ? 0 : Integer.signum(rz));
            }
        }
        var center = new HashSet<BlockPos>();
        for (var pos : line) center.add(new BlockPos(pos.getX(), 0, pos.getZ()));
        center.add(new BlockPos(c.join.getX(), 0, c.join.getZ()));
        var air = new HashSet<BlockPos>();
        for (int i = 0; i < line.size(); i++) {
            var pos = line.get(i);
            int height = narrow ? 3 : i < 5 ? 5 : 3 + (i / 5 % 2);
            for (int y = 0; y < height; y++) air.add(pos.above(y));
            if (i >= length - 4 || (narrow && (i < 3 || i >= length - 9))) continue;
            for (var d : Direction.Plane.HORIZONTAL) {
                var side = pos.relative(d);
                if (center.contains(new BlockPos(side.getX(), 0, side.getZ()))) continue;
                if (i == 0 && d == c.inward.getOpposite()) continue;
                for (int y = 0; y < height - 1; y++) air.add(side.above(y));
            }
        }
        return Set.copyOf(air);
    }
}
