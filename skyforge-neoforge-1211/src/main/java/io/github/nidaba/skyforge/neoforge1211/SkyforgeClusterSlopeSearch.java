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
    private boolean sculpted;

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
                "slopeCandidates", candidateCount, "slopeNarrow", narrow, "slopeInward", option.inward(),
                "slopeSculpted", sculpted));
        return false;
    }

    static boolean nearby(BlockPos first, BlockPos second) {
        return Math.abs(first.getX() - second.getX()) < 16 && Math.abs(first.getZ() - second.getZ()) < 16;
    }

    private boolean qualifies(ServerLevel level, SkyIslandWorldVolumeId owner, SkyforgeClusterEntrance entrance,
            Candidate option) {
        // Select the same terrain-qualified hillside before varying its interior.
        if (!admit(level, owner, entrance, option, shape(option, narrow))) return false;
        sculpted = false;
        if (!narrow) {
            for (int radius : new int[]{3, 2}) {
                var relief = relief(option, radius);
                if (admit(level, owner, new SkyforgeClusterEntrance(), option, relief)) {
                    sculpted = true;
                    return entrance.tryCandidate(level, owner, nativeAir, option, relief);
                }
            }
        }
        return true;
    }

    private boolean admit(ServerLevel level, SkyIslandWorldVolumeId owner, SkyforgeClusterEntrance entrance,
            Candidate option, Set<BlockPos> clearance) {
        for (var p : clearance) {
            if (!SkyforgeClusterCave.buffered(p, q -> !pocket.contains(q))) return false;
        }
        return entrance.tryCandidate(level, owner, nativeAir, option, clearance);
    }

    static Set<BlockPos> shape(Candidate c) {
        return shape(c, false);
    }

    static Set<BlockPos> shape(Candidate c, boolean narrow) {
        return carve(c, narrow, 0);
    }

    static Set<BlockPos> relief(Candidate c, int radius) {
        return carve(c, false, radius);
    }

    private static Set<BlockPos> carve(Candidate c, boolean narrow, int radius) {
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
        if (radius > 0) settleTurns(line);
        var center = new HashSet<BlockPos>();
        for (var pos : line) center.add(new BlockPos(pos.getX(), 0, pos.getZ()));
        center.add(new BlockPos(c.join.getX(), 0, c.join.getZ()));
        var air = new HashSet<BlockPos>();
        for (int i = 0; i < line.size(); i++) {
            var pos = line.get(i);
            if (radius > 0 && i >= 6 && i < length - 6) {
                erode(line, i, radius, center, air);
                continue;
            }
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

    private static boolean bend(ArrayList<BlockPos> line, int i) {
        var before = line.get(i - 1);
        var after = line.get(i + 1);
        return before.getX() != after.getX() && before.getZ() != after.getZ();
    }

    // Move level steps toward bends. Keep both ends fixed and each rise reversible.
    static void settleTurns(ArrayList<BlockPos> line) {
        int first = 6;
        int last = line.size() - 6;
        if (last <= first) return;
        var steps = new ArrayList<Integer>();
        for (int i = first + 1; i <= last; i++) steps.add(i);
        int flats = last - first - (line.get(first).getY() - line.get(last).getY());
        steps.sort(Comparator.comparingInt(i -> bend(line, i) ? 0 :
                bend(line, i - 1) ? 1 : bend(line, i + 1) ? 2 : 3));
        var shelves = new HashSet<>(steps.subList(0, flats));
        int y = line.get(first).getY();
        for (int i = first + 1; i < last; i++) {
            if (!shelves.contains(i)) y--;
            var p = line.get(i);
            line.set(i, new BlockPos(p.getX(), y, p.getZ()));
        }
    }

    // Overlapping asymmetric cuts open the outside of bends and leave raised
    // rock along the walls. Reserve every center column for the guaranteed walk.
    private static void erode(ArrayList<BlockPos> line, int i, int radius, Set<BlockPos> center,
            Set<BlockPos> air) {
        var p = line.get(i);
        var before = line.get(i - 1);
        var after = line.get(i + 1);
        int dx = after.getX() - before.getX();
        int dz = after.getZ() - before.getZ();
        boolean turn = bend(line, i);
        int width = turn ? radius : p.getY() == before.getY() ? 2 : 1;
        int height = turn ? 6 : width == 2 ? 5 : 4;
        int biasX = turn ? 2 * p.getX() - before.getX() - after.getX() : 0;
        int biasZ = turn ? 2 * p.getZ() - before.getZ() - after.getZ() : 0;
        for (int x = -width; x <= width; x++) {
            for (int z = -width; z <= width; z++) {
                boolean spine = x == 0 && z == 0;
                var base = p.offset(x, 0, z);
                if (!spine && center.contains(new BlockPos(base.getX(), 0, base.getZ()))) continue;
                int r2 = x * x + z * z;
                int shell = r2 - x * biasX - z * biasZ;
                if (shell > width * width || Math.abs(x * dx + z * dz) > 3) continue;
                int floor = spine ? 0 : shell >= width * width && x * dz - z * dx > 0 ? 1 : 0;
                int roof = Math.max(floor + 2, height - Math.max(0, shell) * 2 / (width * width));
                for (int y = floor; y < roof; y++) air.add(base.above(y));
            }
        }
    }
}
