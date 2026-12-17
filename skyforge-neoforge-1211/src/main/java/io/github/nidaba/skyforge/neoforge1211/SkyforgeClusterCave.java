package io.github.nidaba.skyforge.neoforge1211;

import io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

/** Retain the lake witness and a native passage in fresh Basin review worlds. */
final class SkyforgeClusterCave {
    private static final int WIDTH = 4;
    private static final int SHELL = 3;
    static final int MAX_COMPONENT = 768;
    static final int MAX_Y = SkyforgeClusterLake.Y - 8 - SHELL - 1;
    private SkyforgeClusterProviderPassage search;
    private SkyforgeClusterProviderPassage.Option option;
    private Integer providerShift;

    Integer providerShift() {
        return providerShift;
    }

    void restoreShift(int shift) {
        providerShift = shift;
    }
    final SkyforgeClusterEntrance entrance = new SkyforgeClusterEntrance();
    private SkyforgeClusterSlopeSearch slopes;

    boolean protects(BlockPos p) {
        return cells.contains(p) || entrance.protects(p);
    }
    private final Set<BlockPos> safe = new LinkedHashSet<>();
    private java.util.Iterator<BlockPos> pending;
    private Selection selection;
    private final Set<BlockPos> proposals = new LinkedHashSet<>();
    private Set<BlockPos> cells = Set.of();
    private Set<BlockPos> pool = Set.of();
    private Set<BlockPos> shallows = Set.of();
    private SkyforgeClusterCascade cascade = SkyforgeClusterCascade.NONE;

    long[] savedCascade() {
        return cascade.column().stream().mapToLong(BlockPos::asLong).sorted().toArray();
    }

    private SkyforgeClusterCascade spring(Set<BlockPos> passage, Set<BlockPos> shore) {
        return SkyforgeClusterCascade.select(passage, shore,
                p -> buffered(p, q -> !entrance.protects(q)));
    }

    void restoreCascade(long[] keys) {
        if (keys.length == 0) return;
        var passage = SkyforgeClusterCavePool.component(cells, BlockPos.of(keys[0]));
        var expected = spring(passage, shallows);
        if (!java.util.Arrays.equals(keys, expected.column().stream().mapToLong(BlockPos::asLong).sorted().toArray())) {
            throw new IllegalStateException("Invalid persisted cave spring");
        }
        cascade = expected;
    }

    boolean water(BlockPos pos) {
        return pool.contains(pos) || shallows.contains(pos) || cascade.column().contains(pos);
    }

    long[] savedShallows() {
        return shallows.stream().mapToLong(BlockPos::asLong).sorted().toArray();
    }

    void restoreShallows(long[] keys) {
        if (keys.length == 0) return;
        var passage = SkyforgeClusterCavePool.component(cells, BlockPos.of(keys[0]));
        var expected = SkyforgeClusterCavePool.shallow(passage);
        if (!java.util.Arrays.equals(keys, expected.stream().mapToLong(BlockPos::asLong).sorted().toArray())
                || entrance.bank(passage, expected) == null) {
            throw new IllegalStateException("Invalid persisted cave shoreline");
        }
        shallows = expected;
    }

    long[] savedPool() {
        return pool.stream().mapToLong(BlockPos::asLong).sorted().toArray();
    }

    void restorePool(long[] keys, SkyforgeClusterLake lake) {
        if (keys.length == 0) return;
        var pocket = SkyforgeClusterCavePool.component(cells, BlockPos.of(keys[0]));
        var expected = SkyforgeClusterCavePool.fill(pocket,
                p -> lake.contains(new BlockPos(p.getX(), SkyforgeClusterLake.Y, p.getZ())));
        if (keys.length != expected.size() || !java.util.Arrays.equals(keys,
                expected.stream().mapToLong(BlockPos::asLong).sorted().toArray())) {
            throw new IllegalStateException("Invalid saved Basin pool");
        }
        pool = expected;
    }
    private Set<BlockPos> extension = Set.of();
    private Set<BlockPos> proposedExtension;

    long[] savedExtension() {
        return extension.stream().mapToLong(BlockPos::asLong).sorted().toArray();
    }

    void restoreExtension(long[] keys) {
        var restored = new HashSet<BlockPos>();
        for (long key : keys) restored.add(BlockPos.of(key));
        if (restored.size() > MAX_COMPONENT || !cells.containsAll(restored)) {
            throw new IllegalStateException("Invalid saved Basin extension");
        }
        extension = Set.copyOf(restored);
    }
    private int index;
    private SkyforgeNativeCarverCursor cursor;
    private boolean finished;

    long[] saved() {
        return cells.stream().mapToLong(BlockPos::asLong).sorted().toArray();
    }

    void restore(long[] saved) {
        // Never retrofit an older lake save, even if there is no cave marker.
        var restored = new HashSet<BlockPos>();
        for (long key : saved) restored.add(BlockPos.of(key));
        cells = Set.copyOf(restored);
        finished = true;
    }

    boolean advance(ServerLevel level, SkyforgeClusterLake lake, SkyIslandWorldVolumeId owner,
            SkyforgeExactVolumeBiomeResolver resolver) {
        if (finished) return true;
        // Virtual carver reads need only the target. Require the whole margin for live reads.
        if (index < WIDTH * WIDTH) {
            var chunk = level.getChunkSource().getChunkNow(22 + index % WIDTH, -4 + index / WIDTH);
            if (chunk == null) return false;
            if (!fresh(chunk.getPos())) return true;
            if (cursor == null) {
                var generator = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
                cursor = SkyforgeRuntimePerformanceMetrics.measure("cluster.caveSetup", () ->
                        new SkyforgeNativeCarverCursor(level, generator, resolver, owner, chunk,
                                chunk.getPos().getMiddleBlockPosition(222), 202, 244));
                cursor.captureAirOnly(proposals);
                // Noise context creation is indivisible. Give it its own service quantum.
                return false;
            }
            long start = System.nanoTime();
            // Keep native random order, yielding between small batches of source checks.
            for (int batch = 0; batch < 12 && !cursor.complete(); batch++) {
                cursor.advance(chunk, 16);
                if (System.nanoTime() - start >= 4_000_000L) break;
            }
            SkyforgeRuntimePerformanceMetrics.recordElapsed("cluster.caveSurvey", System.nanoTime() - start);
            if (cursor.complete()) {
                var result = cursor.result();
                if (result.changedBlocks() != 0 || result.configuredCarvers() == 0) {
                    throw new IllegalStateException("Invalid native cave survey " + result);
                }
                cursor = null;
                index++;
            }
            return false;
        }

        if (selection != null && !selection.done()) {
            SkyforgeRuntimePerformanceMetrics.measure("cluster.caveSelect", () -> selection.advance(256));
            return false;
        }
        for (int x = 21; x <= 26; x++) {
            for (int z = -5; z <= 0; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
                if (!fresh(new ChunkPos(x, z))) return true;
            }
        }
        if (pending == null) pending = proposals.iterator();
        if (pending.hasNext()) {
            SkyforgeRuntimePerformanceMetrics.measure("cluster.caveShell", () -> filter(level, lake, owner));
            return false;
        }
        if (selection == null) {
            selection = new Selection(safe,
                    p -> lake.contains(new BlockPos(p.getX(), SkyforgeClusterLake.Y, p.getZ())));
            return false;
        }
        if (slopes == null) {
            if (selection.route.span() < 4 || selection.overlap == 0 || selection.passage == selection.best) {
                throw new IllegalStateException("Expected distinct protected pool and traversable passage");
            }
            if (search == null) {
                search = new SkyforgeClusterProviderPassage(
                        SkyforgeClusterProviderCaveSurvey.basin(level, owner), selection.best);
            }
            if (!SkyforgeRuntimePerformanceMetrics.measure("cluster.providerPassage",
                    () -> search.advance(level, owner, lake))) return false;
            option = search.best();
            if (option == null) search = null;
            if (option != null) {
                SkyforgeAutomatedAcceptanceHarness.record(Map.of("providerCandidate", option.route().toString(),
                        "providerCandidateShift", option.shift()));
            }
            slopes = new SkyforgeClusterSlopeSearch(option == null ? selection.route : option.route(),
                    option == null ? selection.passage : option.air(), selection.best, 21 * 16, -5 * 16);
        }
        if (proposedExtension == null && !SkyforgeRuntimePerformanceMetrics.measure("cluster.slopeSearch",
                () -> slopes.advance(level, owner, lake, entrance, option != null))) return false;
        if (option != null) {
            if (!slopes.found()) {
                option = null;
                search = null;
                slopes = new SkyforgeClusterSlopeSearch(selection.route, selection.passage, selection.best,
                        21 * 16, -5 * 16);
                return false;
            }
            selection.route = option.route();
            selection.passage = option.air();
            if (proposedExtension == null) {
                proposedExtension = SkyforgeRuntimePerformanceMetrics.measure("cluster.caveExtension",
                        () -> search.continuation(option));
                search = null;
                return false;
            }
        }
        SkyforgeRuntimePerformanceMetrics.measure("cluster.caveCommit", () -> commit(level, lake, owner));
        option = null;
        proposedExtension = null;
        slopes = null;
        return true;
    }

    private boolean fresh(ChunkPos pos) {
        if (SkyforgeNeoForge1211SurfaceStage.clusterGround(pos).isPresent()) return true;
        if (SkyforgeAutomatedAcceptanceHarness.serverMode()) {
            throw new IllegalStateException("Missing fresh Basin ground " + pos);
        }
        cursor = null;
        proposals.clear();
        pending = null;
        selection = null;
        safe.clear();
        finished = true;
        return false;
    }

    private void filter(ServerLevel level, SkyforgeClusterLake lake, SkyIslandWorldVolumeId owner) {
        // Check the real written shell outside the virtual carver read scope.
        var checked = new java.util.HashMap<BlockPos, Boolean>();
        Predicate<BlockPos> solid = p -> checked.computeIfAbsent(p, q -> {
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(q)).orElseThrow();
            if (!ground.owns(owner, q) || lake.contains(q)) return false;
            var state = level.getBlockState(q);
            return state.getFluidState().isEmpty() && state.isCollisionShapeFullBlock(level, q);
        });
        long start = System.nanoTime();
        for (int i = 0; i < 96 && pending.hasNext(); i++) {
            var p = pending.next();
            if (p.getY() <= MAX_Y
                    && level.getBlockState(p).is(Blocks.STONE) && buffered(p, solid)) safe.add(p);
            if (System.nanoTime() - start >= 4_000_000L) break;
        }
    }

    private void commit(ServerLevel level, SkyforgeClusterLake lake, SkyIslandWorldVolumeId owner) {
        var plan = new LinkedHashSet<>(selection.best);
        plan.addAll(selection.passage);
        Set<BlockPos> accepted = Set.of();
        if (option != null && !proposedExtension.isEmpty()) {
            var reach = SkyforgeClusterCaveContinuation.measure(selection.passage, proposedExtension,
                    selection.route.start());
            boolean compatible = entrance.admitsExtension(plan, proposedExtension);
            SkyforgeAutomatedAcceptanceHarness.record(Map.of("extensionProposed", proposedExtension.size(),
                    "extensionReach", String.valueOf(reach), "extensionCompatible", compatible));
            if (reach != null && reach.depth() >= 8 && compatible) {
                accepted = Set.copyOf(proposedExtension);
                plan.addAll(accepted);
            }
        }
        if (selection.overlap == 0 || plan.size() < 64 || selection.route.span() < 4) {
            throw new IllegalStateException("No substantial enclosed cave: proposals=" + proposals.size()
                    + ", route=" + selection.route + ", retained=" + plan.size());
        }
        // No partial save or stale stone replacement across yields. Recheck live terrain
        // and the entire shell immediately before the bounded, single-tick commit.
        var seen = new HashSet<BlockPos>();
        for (var p : plan) {
            if (!level.getBlockState(p).is(Blocks.STONE) || !buffered(p, q -> {
                if (!seen.add(q)) return true;
                var state = level.getBlockState(q);
                return state.getFluidState().isEmpty() && state.isCollisionShapeFullBlock(level, q);
            })) throw new IllegalStateException("Basin terrain changed before cave commit at " + p);
        }
        var nativeAir = Set.copyOf(plan);
        // The sealed pocket is never a route, even above the waterline.
        var passage = new HashSet<>(nativeAir);
        passage.removeAll(selection.best);
        var water = SkyforgeClusterCavePool.fill(selection.best,
                p -> lake.contains(new BlockPos(p.getX(), SkyforgeClusterLake.Y, p.getZ())));
        if (water.isEmpty()) passage.addAll(selection.best);
        plan.addAll(entrance.plan(level, owner, passage));
        // Only the reviewed two-route fixture asks for a dry bank and an upper bypass.
        var visible = Set.<BlockPos>of();
        if (!accepted.isEmpty() && !water.isEmpty()) {
            var candidate = SkyforgeClusterCavePool.shallow(passage);
            var upper = SkyforgeClusterCaveContinuation.measure(selection.passage, accepted, selection.route.start());
            if (entrance.bank(passage, candidate) != null && upper != null
                    && entrance.walkTo(passage, candidate, upper.end()) > 0) visible = candidate;
        }
        if (!water.isEmpty()) {
            for (var p : selection.best) {
                if (!buffered(p, q -> !passage.contains(q) && !entrance.cut(q))) {
                    throw new IllegalStateException("Basin pool lacks a sealed shell at " + p);
                }
            }
        }
        var fall = spring(passage, visible);
        var shore = SkyforgeClusterShore.plan(plan, visible, fall);
        for (var p : shore.keySet()) {
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(p)).orElseThrow();
            if (!ground.owns(owner, p) || plan.contains(p) || lake.contains(p)
                    || !level.getBlockState(p).is(Blocks.STONE)
                    || SkyforgeNeoForge1211SurfaceStage.isSolidOwnedByOtherVolume(
                            owner, p.getX(), p.getY(), p.getZ()).orElse(true)) {
                throw new IllegalStateException("Unqualified Basin shore at " + p);
            }
        }
        var written = new java.util.LinkedHashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        try {
            for (var entry : shore.entrySet()) {
                var p = entry.getKey();
                written.put(p, level.getBlockState(p));
                if (!level.setBlock(p, entry.getValue().block().defaultBlockState(), flags)) {
                    throw new IllegalStateException("Shore write rejected at " + p);
                }
            }
            for (var p : plan) {
                written.put(p, level.getBlockState(p));
                var target = water.contains(p) || visible.contains(p) ? Blocks.WATER : Blocks.CAVE_AIR;
                var block = fall.column().contains(p) ? fall.state(p) : target.defaultBlockState();
                if (!level.setBlock(p, block, flags)) {
                    throw new IllegalStateException("Cave write rejected at " + p);
                }
            }
        } catch (RuntimeException failure) {
            written.forEach((p, state) -> level.setBlock(p, state, flags));
            cells = Set.of();
            entrance.restore(new long[0]);
            throw failure;
        }
        cells = nativeAir;
        pool = water;
        shallows = visible;
        cascade = fall;
        extension = accepted;
        if (option != null) providerShift = option.shift();
        lake.setDirty();
        proposals.clear();
        pending = null;
        selection = null;
        finished = true;
    }

    static boolean buffered(BlockPos pos, Predicate<BlockPos> solid) {
        for (int dx = -SHELL; dx <= SHELL; dx++) {
            for (int dy = -SHELL; dy <= SHELL; dy++) {
                int span = SHELL - Math.abs(dx) - Math.abs(dy);
                for (int dz = -span; dz <= span; dz++) {
                    if (!solid.test(pos.offset(dx, dy, dz))) return false;
                }
            }
        }
        return true;
    }

    static Set<BlockPos> largest(Set<BlockPos> candidates) {
        return select(candidates, p -> false);
    }

    static Set<BlockPos> select(Set<BlockPos> candidates, Predicate<BlockPos> belowLake) {
        var selection = new Selection(new LinkedHashSet<>(candidates), belowLake);
        while (!selection.done()) selection.advance(256);
        return selection.best;
    }

    static final class Selection {
        private final Set<BlockPos> remaining;
        private final Predicate<BlockPos> belowLake;
        private final ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        private Set<BlockPos> component = new LinkedHashSet<>();
        private Set<BlockPos> best = Set.of();
        private long overlap;
        private SkyforgeClusterCaveRoute route = SkyforgeClusterCaveRoute.EMPTY;
        private Set<BlockPos> passage = Set.of();
        private int count;

        Selection(Set<BlockPos> remaining, Predicate<BlockPos> belowLake) {
            this.remaining = remaining;
            this.belowLake = belowLake;
        }

        boolean done() {
            return queue.isEmpty() && remaining.isEmpty();
        }

        void advance(int budget) {
            while (budget-- > 0 && !done()) {
                if (queue.isEmpty()) {
                    var first = remaining.iterator().next();
                    remaining.remove(first);
                    queue.add(first);
                }
                var p = queue.remove();
                component.add(p);
                for (var d : Direction.values()) {
                    var next = p.relative(d);
                    if (remaining.remove(next)) queue.add(next);
                }
                if (queue.isEmpty()) {
                    count++;
                    if (component.size() <= MAX_COMPONENT) {
                        long wet = component.size() >= 64 ? component.stream().filter(belowLake).count() : 0;
                        if (wet > overlap || (wet == overlap && component.size() > best.size())) {
                            best = component;
                            overlap = wet;
                        }
                        var candidate = SkyforgeClusterCaveRoute.best(component);
                        if (candidate.betterThan(route)) {
                            route = candidate;
                            passage = component;
                        }
                    }
                    component = new LinkedHashSet<>();
                }
            }
        }
    }

    void verify(ServerLevel level, SkyforgeClusterLake lake) {
        var baseline = new LinkedHashSet<>(cells);
        baseline.removeAll(extension);
        var parts = new Selection(new LinkedHashSet<>(baseline),
                p -> lake.contains(new BlockPos(p.getX(), SkyforgeClusterLake.Y, p.getZ())));
        while (!parts.done()) parts.advance(256);
        var route = parts.route;
        var retained = new HashSet<>(parts.best);
        retained.addAll(parts.passage);
        if (parts.count > 2 || parts.overlap == 0 || route.span() < 4 || !retained.equals(baseline)) {
            throw new IllegalStateException("Invalid Basin components=" + parts.count + ", route=" + route
                    + ", overlap=" + parts.overlap + ", retained=" + retained.size() + "/" + baseline.size()
                    + ", shift=" + providerShift);
        }
        long digest = 0xcbf29ce484222325L;
        long control = digest;
        int belowLake = 0;
        int edge = 0;
        for (long key : saved()) {
            var pos = BlockPos.of(key);
            var stateAt = level.getBlockState(pos);
            boolean intact = cascade.column().contains(pos) ? stateAt.equals(cascade.state(pos))
                    : water(pos) ? stateAt.is(Blocks.WATER) && stateAt.getFluidState().isSource()
                    : stateAt.is(Blocks.CAVE_AIR);
            if (!intact || !buffered(pos, q -> {
                if (cells.contains(q) || entrance.cut(q)) return true;
                var state = level.getBlockState(q);
                return state.getFluidState().isEmpty() && state.isCollisionShapeFullBlock(level, q);
            })) throw new IllegalStateException("Cave contents or shell lost at " + pos);
            if (lake.contains(new BlockPos(pos.getX(), SkyforgeClusterLake.Y, pos.getZ()))) belowLake++;
            if (pos.getX() == 352 || pos.getX() == 415 || pos.getZ() == -64 || pos.getZ() == -1) edge++;
            digest = (digest ^ key) * 0x100000001b3L;
            if (baseline.contains(pos)) control = (control ^ key) * 0x100000001b3L;
        }
        var walk = new HashSet<>(cells);
        if (!pool.isEmpty()) {
            walk.removeAll(parts.best);
            if (!pool.equals(SkyforgeClusterCavePool.fill(parts.best,
                    p -> lake.contains(new BlockPos(p.getX(), SkyforgeClusterLake.Y, p.getZ()))))) {
                throw new IllegalStateException("Unexpected pool extent");
            }
            for (var p : parts.best) {
                if (!buffered(p, q -> !walk.contains(q) && !entrance.cut(q))) {
                    throw new IllegalStateException("Lost pool separation at " + p);
                }
            }
            long waterDigest = 0xcbf29ce484222325L;
            for (long key : savedPool()) waterDigest = (waterDigest ^ key) * 0x100000001b3L;
            var surface = pool.stream().filter(p -> parts.best.contains(p.above()) && !water(p.above()))
                    .min(java.util.Comparator.comparingLong((BlockPos p) -> p.asLong())).orElseThrow();
            lake.verifyPoolTick(level, surface);
            SkyforgeAutomatedAcceptanceHarness.record(Map.of("cavePoolCells", pool.size(),
                    "cavePoolDigest", Long.toUnsignedString(waterDigest), "cavePoolSurface", surface.toShortString(),
                    "cavePoolAir", parts.best.size() - pool.size(), "cavePoolTickFenced", true));
        }
        if (!shallows.isEmpty()) {
            if (!shallows.equals(SkyforgeClusterCavePool.shallow(walk))) {
                throw new IllegalStateException("Shoreline changed");
            }
            long wetDigest = 0xcbf29ce484222325L;
            for (long key : savedShallows()) wetDigest = (wetDigest ^ key) * 0x100000001b3L;
            var surface = shallows.stream().filter(p -> walk.contains(p.above()) && !water(p.above()))
                    .min(java.util.Comparator.comparingLong((BlockPos p) -> p.asLong())).orElseThrow();
            lake.verifyPoolTick(level, surface);
            SkyforgeAutomatedAcceptanceHarness.record(Map.of("caveShoreCells", shallows.size(),
                    "caveShoreDigest", Long.toUnsignedString(wetDigest), "caveShoreY", surface.getY(),
                    "caveShoreBanks", SkyforgeClusterCavePool.banks(walk, shallows).size(),
                    "caveShoreTickFenced", true));
        }
        var wet = new HashSet<>(shallows);
        wet.addAll(cascade.column());
        if (!cascade.column().isEmpty()) {
            if (!spring(walk, shallows).equals(cascade)) throw new IllegalStateException("Lost spring geometry");
            verifyShore(level);
            var source = cascade.source();
            lake.verifyPoolTick(level, source);
            lake.verifyFallingTick(level, source.below());
            SkyforgeAutomatedAcceptanceHarness.record(Map.of("caveSpringSource", source.toShortString(),
                    "caveSpringHeight", cascade.column().size(), "caveSpringTickFenced", true,
                    "caveSpringLanding", source.below(cascade.column().size()).toShortString()));
        }
        entrance.verify(level, walk, wet);
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("caveControlDigest", Long.toUnsignedString(control),
                "caveExtensionCells", extension.size()));
        if (!extension.isEmpty()) {
            for (var p : extension) {
                if (!buffered(p, q -> !parts.best.contains(q))) {
                    throw new IllegalStateException("Extension approaches the sealed pocket");
                }
            }
            var reach = SkyforgeClusterCaveContinuation.measure(parts.passage, extension, route.start());
            if (reach == null || reach.depth() < 8 || entrance.walkTo(walk, wet, reach.end()) < 1) {
                throw new IllegalStateException("Lost provider continuation");
            }
            SkyforgeAutomatedAcceptanceHarness.record(Map.of("caveExtensionEnd", reach.end().toShortString(),
                    "caveExtensionDepth", reach.depth(), "caveExtensionFloors", reach.floors(),
                    "caveExtensionSteps", entrance.walkTo(walk, wet, reach.end())));
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("caveProviderShift", providerShift == null ? "none" : providerShift.toString(),
                "caveSource", providerShift == null ? "carver" : "provider"));
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("caveCells", cells.size(),
                "caveDigest", Long.toUnsignedString(digest), "caveBelowLake", belowLake,
                "caveComponents", parts.count, "caveWindowEdge", edge,
                "caveFloorCells", route.floorCells(), "caveSpan", route.span(),
                "caveStandingSpace", route.start().toShortString(), "caveRouteEnd", route.end().toShortString()));
    }

    private void verifyShore(ServerLevel level) {
        var carved = new HashSet<>(cells);
        for (long cut : entrance.saved()) carved.add(BlockPos.of(cut));
        var shore = SkyforgeClusterShore.plan(carved, shallows, cascade);
        long digest = 0xcbf29ce484222325L;
        var counts = new java.util.EnumMap<SkyforgeClusterShore.Material, Integer>(SkyforgeClusterShore.Material.class);
        for (long key : shore.keySet().stream().mapToLong(BlockPos::asLong).sorted().toArray()) {
            var p = BlockPos.of(key);
            var material = shore.get(p);
            var state = level.getBlockState(p);
            if (!state.is(material.block()) || !state.isCollisionShapeFullBlock(level, p)
                    || !state.getFluidState().isEmpty()) {
                throw new IllegalStateException("Lost Basin shore material at " + p);
            }
            counts.merge(material, 1, Integer::sum);
            digest = ((digest ^ key) * 0x100000001b3L ^ material.name().hashCode()) * 0x100000001b3L;
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("caveBankDigest", Long.toUnsignedString(digest),
                "caveBankClay", counts.getOrDefault(SkyforgeClusterShore.Material.CLAY, 0),
                "caveBankTuff", counts.getOrDefault(SkyforgeClusterShore.Material.TUFF, 0),
                "caveBankMoss", counts.getOrDefault(SkyforgeClusterShore.Material.MOSS, 0)));
    }
}
