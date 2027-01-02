package io.github.nidaba.skyforge.neoforge1211;

import io.github.nidaba.skyforge.world.SkyIslandWorldVolume;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** Fresh hub members only. A single rigid translation keeps native vertical runs intact. */
final class SkyforgeClusterHubCaves {
    private static final int MIN_COMPONENT = 32;
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private final Map<String, Search> searches = new HashMap<>();
    private final Map<String, ResourceKey<Biome>> pending = new HashMap<>();
    private final Map<String, Set<BlockPos>> pendingSoil = new HashMap<>();

    // OreFeature samples adjacent air. Keep the reviewed voids unchanged
    // until every origin in this member has finished its native ore pass.
    boolean finish(ServerLevel level, String label, Set<Long> keys, int ordinal) {
        var land = pending.get(label);
        if (land == null) return true;
        for (long key : keys) {
            if (level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key)) == null) return false;
        }
        var air = passages.get(label);
        var formations = SkyforgeRuntimePerformanceMetrics.measure("cluster.interiorRecipes", () ->
                new SkyforgeClusterInteriorRecipes(level, air, land).plan(SkyforgeClusterSummits.water(ordinal), label));
        var old = new HashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
        try {
            for (var entry : formations.entrySet()) {
                var p = entry.getKey();
                if (!air.contains(p) || !level.getBlockState(p).isAir())
                    throw new IllegalStateException("Invalid interior formation at " + p);
                old.put(p, level.getBlockState(p));
                if (!level.setBlock(p, entry.getValue(), FLAGS))
                    throw new IllegalStateException("Failed interior formation at " + p);
            }
            Search.linePassage(level, SkyforgeClusterLake.data(level), pendingSoil.get(label), old,
                    SkyforgeNeoForge1211DevRuntime.catalog().volumes().get(ordinal));
        } catch (RuntimeException failure) {
            old.forEach((p, state) -> level.setBlock(p, state, FLAGS));
            throw failure;
        }
        decorations.get(label).addAll(formations.keySet());
        formations.keySet().forEach(this::protect);
        pending.remove(label);
        pendingSoil.remove(label);
        SkyforgeClusterLake.data(level).setDirty();
        return true;
    }
    private final Map<String, Set<BlockPos>> passages = new HashMap<>();
    private final Map<String, Set<BlockPos>> openings = new HashMap<>();
    private final Map<String, SkyforgeClusterAquifer> pools = new HashMap<>();
    private final Map<String, Set<BlockPos>> decorations = new HashMap<>();

    private void rememberPool(String label, SkyforgeClusterAquifer pool) {
        pools.put(label, pool);
        pool.water.forEach(this::protect);
        pool.head.forEach(this::protect);
    }
    private final it.unimi.dsi.fastutil.longs.LongOpenHashSet protectedCells =
            new it.unimi.dsi.fastutil.longs.LongOpenHashSet();

    private void protect(BlockPos p) { protectedCells.add(p.asLong()); }

    private final SkyforgeClusterCaveShell.Protection openPassages =
            new SkyforgeClusterCaveShell.Protection(Set.of());

    boolean protects(BlockPos p) { return protectedCells.contains(p.asLong()) || openPassages.contains(p); }
    void auditField(ServerLevel level, String label, Set<Long> water,
            net.minecraft.resources.ResourceKey<net.minecraft.world.level.biome.Biome> land) {
        SkyforgeClusterBiomeField.audit(level, label, passages.getOrDefault(label, Set.of()), water, land);
    }
    boolean air(String label, BlockPos p) { return passages.getOrDefault(label, Set.of()).contains(p); }

    private void remember(String label, Set<BlockPos> air, Set<BlockPos> exterior,
            SkyforgeClusterCaveShell.Protection protection) {
        // Both the detached plan and restore transfer their final dry set.
        passages.put(label, java.util.Collections.unmodifiableSet(air));
        openings.put(label, java.util.Collections.unmodifiableSet(new HashSet<>(exterior)));
        for (var p : exterior) {
            protect(p);
            protect(p.below());
        }
        if (!exterior.isEmpty()) openPassages.absorb(protection);
    }

    // No tickets or retained level/chunk references. A missing fresh sample
    // on reopen never authorizes excavation in an existing save.
    void traceAquifer(String label, SkyforgeClusterAquiferForecast forecast) {
        searches.get(label).trace = forecast;
    }

    void begin(String label, SkyIslandWorldVolume volume, ResourceKey<Biome> land) {
        searches.put(label, new Search(volume, land));
    }

    boolean ready(ServerLevel level, SkyforgeClusterLake lake, String label, Set<Long> keys) {
        var search = searches.get(label);
        if (search == null) return true;
        if (search.footprint == null) {
            search.footprint = new HashSet<>(keys);
            search.chunks = keys.stream().mapToLong(Long::longValue).sorted().toArray();
            search.captureEarly();
        }
        long searchStart = System.nanoTime();
        boolean planning = search.shell != null;
        boolean complete = search.advance(level, lake);
        SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(label + (planning ? "Shell" : "Search"), searchStart);
        if (!complete) return false;
        long commitStart = System.nanoTime();
        long commitCpu = cpuTime();
        searches.remove(label);
        if (SkyforgeAutomatedAcceptanceHarness.serverMode())
            System.out.println("Native cave selection " + label + " cells=" + search.best.size());
        boolean committed = !search.best.isEmpty() && search.commit(level, lake);
        if (!committed && !search.early.isEmpty())
            throw new IllegalStateException("Early passage failed final admission " + label);
        if (committed) {
            long publishStart = System.nanoTime();
            var plan = search.geometry.join().plan();
            remember(label, plan.dry(), search.exterior, plan.protection());
            rememberPool(label, search.pool);
            decorations.put(label, search.decorated);
            pending.put(label, search.land);
            pendingSoil.put(label, search.soil);
            search.decorated.forEach(this::protect);
            lake.setDirty();
            SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(label + "Publish", publishStart);
        }
        SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(label + "Commit", commitStart);
        recordCpu(label + "CommitCpuUs", commitCpu);
        return true;
    }

    // Diagnostic only. Never enable thread timing or change JVM settings on behalf of a server.
    private static long cpuTime() {
        if (!SkyforgeAutomatedAcceptanceHarness.serverMode()) return -1;
        var bean = java.lang.management.ManagementFactory.getThreadMXBean();
        return bean.isCurrentThreadCpuTimeSupported() && bean.isThreadCpuTimeEnabled()
                ? bean.getCurrentThreadCpuTime() : -1;
    }

    private static void recordCpu(String key, long begin) {
        if (begin < 0) return;
        long end = cpuTime();
        if (end >= begin) SkyforgeAutomatedAcceptanceHarness.record(Map.of(key, (end - begin) / 1000));
    }

    // Keep whole dry components, including vertical shafts and sealed chambers.
    // Only remove tiny disconnected noise pockets. No floor or walk requirement.
    static final class Networks {
        private final Set<BlockPos> selected = new LinkedHashSet<>();

        void consider(Set<BlockPos> patch) {
            if (patch.size() >= MIN_COMPONENT) selected.addAll(patch);
        }

        Set<BlockPos> select() { return selected; }
    }


    record ShellProof(Object ground, Object water, java.util.BitSet admitted) {
        boolean current(Object groundStamp, Object waterStamp) {
            return ground == groundStamp && water == waterStamp;
        }
    }

    private static final class Search {
        private final SkyIslandWorldVolume volume;
        private final ResourceKey<Biome> land;
        private Set<Long> footprint;
        private long[] chunks;
        private final int water;
        private final Set<BlockPos> remaining = new LinkedHashSet<>();
        private Set<BlockPos> best = Set.of();
        private final Networks networks = new Networks();
        private final Set<BlockPos> exterior = new HashSet<>();
        private final Set<BlockPos> approach = new LinkedHashSet<>();
        private final Set<BlockPos> cuts = new LinkedHashSet<>();
        private final SkyforgeClusterAquifer pool = new SkyforgeClusterAquifer();
        private SkyforgeClusterAquiferForecast trace;
        private final Set<BlockPos> decorated = new HashSet<>();
        private Map<BlockPos, Integer> candidateSites;
        private java.util.Iterator<Long> siteOrigins;
        private int column;
        private int waits;
        private final Map<BlockPos, net.minecraft.world.level.block.state.BlockState> early = new HashMap<>();

        private void captureEarly() {
            int count = 0, carved = 0, carvers = 0;
            long total = 0, peak = 0;
            for (long key : chunks) {
                var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(key)).orElse(null);
                if (ground == null || ground.earlyNanos == 0) continue;
                count++;
                if (!ground.earlyAir.isEmpty()) carved++;
                total += ground.earlyNanos;
                peak = Math.max(peak, ground.earlyNanos);
                early.putAll(ground.earlyAir);
                carvers += ground.earlyCarvers;
            }
            int seams = 0, pairs = 0;
            for (var p : early.keySet()) {
                if (!SkyforgeClusterEarlyCave.interior(p.getX() & 15)
                        || !SkyforgeClusterEarlyCave.interior(p.getZ() & 15)) seams++;
                if ((p.getX() & 15) == 15 && early.containsKey(p.east())) pairs++;
                if ((p.getZ() & 15) == 15 && early.containsKey(p.south())) pairs++;
            }
            if (count > 0) SkyforgeAutomatedAcceptanceHarness.record(Map.of(
                    "earlyCaveSeamCells", seams, "earlyCavePairs", pairs, "earlyCaveCarvers", carvers,
                    "earlyCaveChunks", count, "earlyCaveCarved", carved, "earlyCaveCells", early.size(),
                    "earlyCaveTotalUs", total / 1000, "earlyCavePeakUs", peak / 1000));
        }

        private net.minecraft.world.level.block.state.BlockState original(BlockPos p,
                net.minecraft.world.level.block.state.BlockState actual) {
            if (!actual.is(Blocks.CAVE_AIR)) return actual;
            return early.getOrDefault(p, actual);
        }
        private SkyforgeClusterCaveShell shell;
        private java.util.concurrent.CompletableFuture<SkyforgeClusterAquifer.Components> survey;
        private java.util.concurrent.CompletableFuture<SkyforgeClusterCaveShell.Prepared> geometry;
        private final Set<Long> exclusive = new HashSet<>();
        private SkyforgeNeoForge1211ChunkAdapter checkedAdapter;

        Search(SkyIslandWorldVolume volume, ResourceKey<Biome> land) {
            this.land = land;
            this.volume = volume;
            int ordinal = volume.id().groupOrdinal();
            water = SkyforgeClusterSummits.water(ordinal);
        }

        private boolean aquiferSafe(ServerLevel level, SkyforgeClusterLake lake, SkyforgeClusterGround ground,
                                    LevelChunk chunk, BlockPos p, Map<BlockPos, Boolean> checked) {
            if (!ground.owns(volume.id(), p)) {
                if (trace != null) trace.reject(p, "Ownership");
                return false;
            }
            var state = original(p, chunk.getBlockState(p));
            if (!SkyforgeClusterGeology.host(state)) {
                if (trace != null) trace.reject(p, "Host_" + material(state));
                return false;
            }
            return SkyforgeClusterCave.buffered(p, q -> {
                if (checked.computeIfAbsent(q, key -> solid(level, lake, key))) return true;
                if (trace != null) trace.reject(p, shellReason(level, lake, q));
                return false;
            });
        }

        private static String material(BlockState state) {
            return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock())
                    .toString().replace(':', '_');
        }

        private String shellReason(ServerLevel level, SkyforgeClusterLake lake, BlockPos p) {
            var pos = new ChunkPos(p);
            if (!footprint.contains(pos.toLong())) return "Footprint";
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(pos).orElse(null);
            if (ground == null || !ground.owns(volume.id(), p)) return "ShellOwnership";
            if (lake.contains(p)) return "Lake";
            var chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk == null) return "Unavailable";
            return "Shell_" + material(original(p, chunk.getBlockState(p)));
        }

        private boolean solid(ServerLevel level, SkyforgeClusterLake lake, BlockPos p) {
            var pos = new ChunkPos(p);
            if (!footprint.contains(pos.toLong())) return false;
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(pos).orElse(null);
            if (ground == null || !ground.owns(volume.id(), p) || lake.contains(p)) return false;
            var chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk == null) return false;
            var state = original(p, chunk.getBlockState(p));
            return fullBlock(chunk, p, state);
        }

        private static boolean fullBlock(LevelChunk chunk, BlockPos p, BlockState state) {
            return state.getFluidState().isEmpty() && !(state.getBlock() instanceof FallingBlock)
                    && state.isCollisionShapeFullBlock(chunk, p);
        }

        // Permit air only above a real, dry, supported top. Never use a side
        // void, an interior gap or a missing neighbour as daylight.
        private boolean daylight(ServerLevel level, SkyforgeClusterLake lake, BlockPos p) {
            var pos = new ChunkPos(p);
            if (!footprint.contains(pos.toLong()) || lake.contains(p)) return false;
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(pos).orElse(null);
            if (ground == null) return false;
            int y = ground.firstFree(volume.id(), p.getX(), p.getZ(), level.getMinBuildHeight(),
                    level.getHeight()).orElse(Integer.MAX_VALUE);
            if (y > p.getY() || y < p.getY() - 12 || !level.getBlockState(p).isAir()) return false;
            var floor = new BlockPos(p.getX(), y - 1, p.getZ());
            return solid(level, lake, floor) && solid(level, lake, floor.below(3))
                    && level.getBlockState(floor.above()).isAir();
        }

        private boolean terrain(ServerLevel level, SkyforgeClusterLake lake, BlockPos p) {
            if (!solid(level, lake, p)) return false;
            var state = original(p, level.getBlockState(p));
            return terrainMaterial(state);
        }

        private static boolean terrainMaterial(BlockState state) {
            return SkyforgeClusterGeology.host(state)
                    || state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK)
                    || state.is(Blocks.COARSE_DIRT) || state.is(Blocks.ANDESITE);
        }

        private void extend(ServerLevel level, SkyforgeClusterLake lake) {
            if (best.isEmpty()) return;
            approach.removeAll(best);
            var fringe = new LinkedHashSet<BlockPos>();
            var queue = new java.util.ArrayDeque<BlockPos>();
            for (var p : best) for (var d : net.minecraft.core.Direction.values()) {
                var q = p.relative(d);
                if (approach.remove(q)) queue.add(q);
            }
            while (!queue.isEmpty()) {
                var p = queue.remove();
                fringe.add(p);
                for (var d : net.minecraft.core.Direction.values()) {
                    var q = p.relative(d);
                    if (approach.remove(q)) queue.add(q);
                }
            }
            if (fringe.isEmpty()) return;
            var combined = new LinkedHashSet<>(best);
            combined.addAll(fringe);
            var exposed = new HashSet<BlockPos>();
            for (var p : fringe) {
                if (!combined.contains(p.above()) && daylight(level, lake, p.above())) {
                    var foot = p;
                    while (combined.contains(foot.below())) foot = foot.below();
                    if (foot.getY() < p.getY()) exposed.add(foot);
                }
            }
            var route = SkyforgeClusterDaylight.find(combined, exposed);
            if (route == null) return;
            best = combined;
        }

        // Cache only membership in the fixed shell order. No live blocks, levels,
        // chunks or ground objects survive the tick through this proof.
        private final Map<Long, ShellProof> shellProofs = new HashMap<>();
        private java.util.Iterator<Map.Entry<Long, java.util.List<BlockPos>>> shellCursor;

        private void stageShell(SkyforgeClusterLake lake) {
            long start = System.nanoTime();
            if (shellCursor == null) shellCursor = shell.batches().entrySet().iterator();
            for (int n = 0; n < 12 && shellCursor.hasNext(); n++) {
                var batch = shellCursor.next();
                var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(batch.getKey())).orElse(null);
                if (ground == null) continue;
                var cells = batch.getValue();
                var admitted = new java.util.BitSet(cells.size());
                for (int i = 0; i < cells.size(); i++) {
                    var p = cells.get(i);
                    if (ground.owns(volume.id(), p) && !lake.contains(p)) admitted.set(i);
                }
                shellProofs.put(batch.getKey(), new ShellProof(ground.ownershipStamp(), lake.waterStamp(), admitted));
            }
            SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(
                    "member" + volume.id().groupOrdinal() + "ShellPrep", start);
        }

        boolean advance(ServerLevel level, SkyforgeClusterLake lake) {
            // Don't let a transient unload truncate a component or its shell.
            for (long key : chunks) {
                if (level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key)) == null) {
                    if (SkyforgeAutomatedAcceptanceHarness.serverMode() && ++waits == 200)
                        throw new IllegalStateException("Missing cave proof chunk " + new ChunkPos(key));
                    return false;
                }
            }
            long started = System.nanoTime();
            if (shell != null) {
                if (!geometry.isDone()) return false;
                var plan = geometry.join().plan();
                if (candidateSites == null && SkyforgeNeoForge1211BiomePopulationDevRuntime.stageCaveSites(
                        volume.id().groupOrdinal()) && SkyforgeClusterCaveHabitat.canStage(level)) {
                    candidateSites = new HashMap<>();
                    siteOrigins = plan.origins().iterator();
                }
                if (siteOrigins != null && siteOrigins.hasNext()) {
                    // Each recipe resets its RNG per source origin. The merged
                    // flags are order-independent and placement remains sorted.
                    var batch = new java.util.ArrayList<Long>(12);
                    while (batch.size() < 12 && siteOrigins.hasNext()) batch.add(siteOrigins.next());
                    SkyforgeClusterCaveHabitat.collect(level, water, plan.air(), batch, candidateSites);
                    SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(
                            "member" + volume.id().groupOrdinal() + "Sites", started);
                    if (shellCursor == null || shellCursor.hasNext()) stageShell(lake);
                    return false;
                }
                // A sole candidate for a whole chunk excludes other owners
                // for every in-height point. Ambiguous chunks use exact checks.
                checkedAdapter = SkyforgeNeoForge1211SurfaceStage.activeAdapter();
                for (long key : chunks) {
                    var chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
                    var candidates = checkedAdapter.candidateVolumes(chunk);
                    if (candidates.size() == 1 && candidates.getFirst().id().equals(volume.id()))
                        exclusive.add(key);
                }
                return true;
            }
            var checked = new HashMap<BlockPos, Boolean>();
            var edge = new HashMap<BlockPos, Boolean>();
            do {
                if (column < chunks.length * 256) {
                    int index = column >> 8;
                    var pos = new ChunkPos(chunks[index]);
                    var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(pos).orElse(null);
                    if (ground == null || ground.caveSample == null) {
                        column = (index + 1) * 256;
                        continue;
                    }
                    var chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
                    if (chunk == null) return false;
                    if ((column & 255) == 0)
                        SkyforgeClusterSourceCarvers.collect(ground.caveSample, pos, water - ground.sourceWater,
                                p -> SkyforgeClusterSourceCarvers.outsideSpawn(p)
                                        && ground.owns(volume.id(), p) && SkyforgeClusterGeology.host(original(p, chunk.getBlockState(p)))
                                        && SkyforgeClusterCave.buffered(p, q -> checked.computeIfAbsent(q,
                                                key -> solid(level, lake, key))), cuts);
                    int until = column + 16;
                    for (; column < until; column++) {
                        int i = column & 255;
                        int x = pos.getMinBlockX() + (i & 15), z = pos.getMinBlockZ() + (i >> 4);
                        int free = ground.firstFree(volume.id(), x, z, level.getMinBuildHeight(),
                                level.getHeight()).orElse(Integer.MIN_VALUE);
                        if (free != Integer.MIN_VALUE && (Math.abs(x) > 12 || Math.abs(z) > 12)) {
                            SkyforgeClusterProviderPassage.collect(ground.caveSample, pos, i, water - ground.sourceWater,
                                    p -> p.getY() >= free - 20 && p.getY() < free + 12
                                            && (p.getY() >= free || (terrain(level, lake, p)
                                            && SkyforgeClusterCave.buffered(p, q -> edge.computeIfAbsent(q,
                                            k -> solid(level, lake, k) || daylight(level, lake, k))))), approach);
                            for (int y = free; y < free + 12; y++) approach.remove(new BlockPos(x, y, z));
                        }
                        pool.collect(ground.caveSample, pos, i, water - ground.sourceWater,
                                p -> aquiferSafe(level, lake, ground, chunk, p, checked));
                        SkyforgeClusterProviderPassage.collectVolume(ground.caveSample, pos, i,
                                water - ground.sourceWater, p -> ground.earlyAir.containsKey(p) || (ground.owns(volume.id(), p)
                                        && SkyforgeClusterGeology.host(original(p, chunk.getBlockState(p)))
                                        && SkyforgeClusterCave.buffered(p, q ->
                                                checked.computeIfAbsent(q, key -> solid(level, lake, key)))), remaining);
                    }
                } else if (survey == null) {
                    if (trace != null) trace.captureCandidates(pool);
                    survey = trace == null ? pool.survey() : pool.survey(trace.surveyPlan());
                } else if (!remaining.isEmpty()) {
                    networks.consider(SkyforgeClusterProviderPassage.take(remaining, Integer.MAX_VALUE));
                } else {
                    best = networks.select();
                    if (best.isEmpty() && !survey.isDone()) return false;
                    extend(level, lake);
                    SkyforgeClusterSourceCarvers.integrate(best, cuts, "member" + volume.id().groupOrdinal());
                    if (SkyforgeAutomatedAcceptanceHarness.serverMode())
                        System.out.println("Native aquifer candidates " + volume.id().groupOrdinal()
                                + " water=" + pool.water.size() + " headroom=" + pool.head.size());
                    if (best.isEmpty()) {
                        survey.join();
                        return true;
                    }
                    shell = new SkyforgeClusterCaveShell(best);
                    geometry = SkyforgeClusterCaveShell.prepare(shell, pool, survey, early.keySet(),
                            SkyforgeClusterBiomeField.snapshot(chunks, water));
                    return false;
                }
            } while (System.nanoTime() - started < 3_000_000L);
            return false;
        }

        // A raised provider surface can bury the original dirt mantle. After
        // cutting the mouth use actual cover, not biome identity or old height.
        private final Set<BlockPos> soil = new HashSet<>();

        private static void linePassage(ServerLevel level, SkyforgeClusterLake lake, Set<BlockPos> shell,
                Map<BlockPos, net.minecraft.world.level.block.state.BlockState> written, SkyIslandWorldVolume volume) {
            int count = 0, buried = 0;
            String witness = "none";
            for (var p : shell) {
                if (!loaded(level, p).getBlockState(p).is(Blocks.DIRT)) continue;
                if (lake.protectsBank(p) || lake.contains(p)) continue;
                int top = terrainTop(level, p);
                if (!deepSoil(top, p.getY())) continue;
                var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(p)).orElseThrow();
                if (!ground.owns(volume.id(), p) || SkyforgeNeoForge1211SurfaceStage.isSolidOwnedByOtherVolume(
                        volume.id(), p.getX(), p.getY(), p.getZ()).orElse(true)) continue;
                if (top - p.getY() >= MinecraftNativeSurfaceSnapshot.SURFACE_STRATA_DEPTH) buried++;
                if (count++ == 0) witness = p.toShortString();
                written.putIfAbsent(p, level.getBlockState(p));
                if (!level.setBlock(p, Blocks.STONE.defaultBlockState(), FLAGS))
                    throw new IllegalStateException("Cave mantle write failed " + p);
            }
            String prefix = "member" + volume.id().groupOrdinal() + "Mantle";
            SkyforgeAutomatedAcceptanceHarness.record(Map.of(prefix + "Stone", count, prefix + "Buried", buried,
                    prefix + "At", witness));
        }

        // Local to one synchronous pre-write validation. Never retain loaded
        // chunks between ticks or send them to the geometry worker.
        private record LiveChunk(LevelChunk chunk, SkyforgeClusterGround ground, boolean exclusiveOwner) {}

        private final class Validation {
            private final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<LiveChunk> live =
                    new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
            private final ServerLevel level;
            private final SkyforgeClusterLake lake;

            Validation(ServerLevel level, SkyforgeClusterLake lake) {
                this.level = level;
                this.lake = lake;
                for (long key : chunks) {
                    var chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
                    var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(key)).orElse(null);
                    if (chunk != null && ground != null) live.put(key, new LiveChunk(chunk, ground, exclusive.contains(key)));
                }
            }

            private BlockState read(LiveChunk local, BlockPos p) {
                if (local == null || !local.ground().owns(volume.id(), p) || lake.contains(p)) return null;
                return liveState(local, p);
            }

            private BlockState liveState(LiveChunk local, BlockPos p) {
                var state = original(p, local.chunk().getBlockState(p));
                return fullBlock(local.chunk(), p, state) ? state : null;
            }

            boolean shellValid(SkyforgeClusterCaveShell boundary, boolean allowDaylight) {
                int reused = 0;
                for (var batch : boundary.batches().entrySet()) {
                    var local = live.get(batch.getKey().longValue());
                    if (local == null) return false;
                    var proof = boundary == shell ? shellProofs.get(batch.getKey()) : null;
                    boolean current = proof != null && proof.current(local.ground().ownershipStamp(), lake.waterStamp());
                    var cells = batch.getValue();
                    if (current) reused += cells.size();
                    for (int i = 0; i < cells.size(); i++) {
                        var p = cells.get(i);
                        if (current ? proof.admitted().get(i) && liveState(local, p) != null : read(local, p) != null)
                            continue;
                        if (!allowDaylight || !daylight(level, lake, p)) return false;
                        exterior.add(p);
                    }
                }
                if (boundary == shell && SkyforgeAutomatedAcceptanceHarness.serverMode())
                    SkyforgeAutomatedAcceptanceHarness.record(Map.of(
                            "member" + volume.id().groupOrdinal() + "StagedShellCells", reused,
                            "member" + volume.id().groupOrdinal() + "TotalShellCells", boundary.positions().size()));
                return true;
            }

            boolean otherOwner(LiveChunk local, BlockPos p) {
                if (local.exclusiveOwner() && !level.isOutsideBuildHeight(p)) return false;
                return checkedAdapter.isSolidOwnedByOtherVolume(volume.id(), p.getX(), p.getY(), p.getZ());
            }

            boolean owned(BlockPos p, boolean requireTerrain) {
                var local = live.get(ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4));
                var state = read(local, p);
                if (state == null || (requireTerrain && !terrainMaterial(state))) return false;
                return !otherOwner(local, p);
            }

            boolean poolValid(SkyforgeClusterCaveShell.Prepared prepared) {
                if (!shellValid(prepared.wet(), false)) return false;
                var plan = prepared.plan();
                int runs = 0;
                long previous = Long.MIN_VALUE;
                LiveChunk local = null;
                for (int i = 0; i < plan.wetCount(); i++) {
                    var p = plan.order()[i];
                    long key = ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4);
                    if (key != previous) {
                        previous = key;
                        local = live.get(key);
                        runs++;
                    }
                    if (read(local, p) == null || otherOwner(local, p)) return false;
                }
                if (SkyforgeAutomatedAcceptanceHarness.serverMode())
                    SkyforgeAutomatedAcceptanceHarness.record(Map.of("member" + volume.id().groupOrdinal()
                            + "WetChunkRuns", runs));
                return true;
            }
        }

        boolean commit(ServerLevel level, SkyforgeClusterLake lake) {
            if (checkedAdapter != SkyforgeNeoForge1211SurfaceStage.activeAdapter())
                throw new IllegalStateException("Cave ownership binding changed");
            String label = "member" + volume.id().groupOrdinal();
            long validateCpu = cpuTime();
            long start = System.nanoTime();
            var prepared = geometry.join();
            if (trace != null) SkyforgeAutomatedAcceptanceHarness.record(Map.of(
                    label + "SurveyReused", trace.surveyPlan().reused(survey.join()) ? 1 : 0));
            var plan = prepared.plan();
            if (SkyforgeAutomatedAcceptanceHarness.serverMode())
                SkyforgeAutomatedAcceptanceHarness.record(Map.of(label + "PoolSurveyUs", prepared.surveyNanos() / 1000,
                        label + "PoolWaitUs", prepared.waitNanos() / 1000, label + "PoolSealUs", prepared.sealNanos() / 1000));
            int verified = 0;
            var validation = new Validation(level, lake);
            for (var batch : plan.preCarved().entrySet()) {
                var local = java.util.Objects.requireNonNull(validation.live.get(batch.getKey().longValue()));
                for (var p : batch.getValue()) {
                    if (!local.chunk().getBlockState(p).is(Blocks.CAVE_AIR)
                            || validation.otherOwner(local, p))
                        throw new IllegalStateException("Early cave changed at " + p);
                    verified++;
                }
            }
            // A passage cell must itself be solid terrain. Only the disjoint
            // outer shell may use the supported daylight exception.
            SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(label + "EarlyCheck", start);
            long boundaryStart = System.nanoTime();
            if (!validation.shellValid(shell, true)) return false;
            SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(label + "Boundary", boundaryStart);
            long dryStart = System.nanoTime();
            for (int i = plan.wetCount(); i < plan.order().length; i++) {
                var p = plan.order()[i];
                if (!validation.owned(p, true)) return false;
            }
            SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(label + "DryCheck", dryStart);
            long poolStart = System.nanoTime();
            if (!validation.poolValid(prepared)) {
                candidateSites = null;
                pool.water.clear();
                pool.head.clear();
                // A rejected aquifer must contribute neither headroom nor biome votes.
                plan = SkyforgeClusterCaveShell.plan(best, Set.of(), Set.of(), Set.of(), early.keySet(),
                        SkyforgeClusterBiomeField.snapshot(chunks, water));
            }
            SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(label + "PoolCheck", poolStart);
            SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(label + "Validate", start);
            recordCpu(label + "ValidateCpuUs", validateCpu);
            long writeCpu = cpuTime();
            start = System.nanoTime();
            var written = new HashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
            var order = plan.order();
            var biomeUndo = new java.util.ArrayList<SkyforgeClusterBiomeField.Change>();
            var old = new net.minecraft.world.level.block.state.BlockState[order.length];
            int saved = 0;
            long dryStartNanos = start;
            int late = order.length - plan.wetCount();
            boolean profileWrites = plan.wetCount() > 0 && SkyforgeAutomatedAcceptanceHarness.serverMode()
                    && Boolean.parseBoolean(System.getenv("SF_STALL_PROBE"));
            long interiorNanos = 0, boundaryNanos = 0, headNanos = 0;
            // Only the admitted plan still has wet edits after the live pool veto.
            // Round-robin source positions alone so headroom cannot bias the schedule.
            int sourceOrdinal = 0;
            if (verified != early.size() || verified + late != best.size())
                throw new IllegalStateException("Early cave partition mismatch");
            try {
                LevelChunk host = null;
                for (int i = 0; i < order.length; i++) {
                    var p = order[i];
                    if (i < plan.wetCount()) {
                        int x = p.getX() >> 4, z = p.getZ() >> 4;
                        if (host == null || host.getPos().x != x || host.getPos().z != z)
                            host = validation.live.get(ChunkPos.asLong(x, z)).chunk();
                        old[i] = host.getBlockState(p);
                    } else old[i] = level.getBlockState(p);
                    saved = i + 1;
                    var block = plan.sources().get(i) ? Blocks.WATER : Blocks.CAVE_AIR;
                    long before = profileWrites && i < plan.wetCount() ? System.nanoTime() : 0;
                    int delay = block == Blocks.WATER && plan.wetCount() >= SkyforgeClusterCaveShell.LARGE_POOL_EDITS
                            ? sourceOrdinal++ & 15 : 0;
                    boolean placed = delay == 0 ? level.setBlock(p, block.defaultBlockState(), FLAGS)
                            : SkyforgeGeneratedFluidPropagationStage.placeSealedSource(level, p, FLAGS, delay);
                    if (!placed)
                        throw new IllegalStateException("Failed native passage write at " + p);
                    if (profileWrites && i < plan.wetCount()) {
                        long cost = System.nanoTime() - before;
                        if (plan.interior().get(i)) interiorNanos += cost;
                        else if (plan.sources().get(i)) boundaryNanos += cost;
                        else headNanos += cost;
                    }
                    if (saved == plan.wetCount()) {
                        SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(label + "WetWrite", start);
                        recordCpu(label + "WetWriteCpuUs", writeCpu);
                        if (profileWrites) SkyforgeAutomatedAcceptanceHarness.record(Map.of(
                                label + "InnerSourceUs", interiorNanos / 1000,
                                label + "InnerSourceCount", plan.interior().cardinality(),
                                label + "EdgeSourceUs", boundaryNanos / 1000,
                                label + "EdgeSourceCount", plan.sources().cardinality() - plan.interior().cardinality(),
                                label + "HeadAirUs", headNanos / 1000,
                                label + "HeadAirCount", plan.wetCount() - plan.sources().cardinality()));
                        dryStartNanos = System.nanoTime();
                    }
                }
                if (late > 0) SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(label + "DryWrite", dryStartNanos);
                if (!early.isEmpty()) {
                    SkyforgeAutomatedAcceptanceHarness.record(Map.of("earlyCaveReused", verified,
                            "earlyCaveLateDry", late, "earlyCaveBatches", plan.preCarved().size()));
                }
                SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(label + "Write", start);
                start = System.nanoTime();
                // Keep the original host materials through native ore and moss
                // placement. Trees can also turn a grass support into dirt.
                for (var p : shell.faces()) {
                    if (exterior.contains(p)) continue;
                    var state = loaded(level, p).getBlockState(p);
                    if (state.is(net.minecraft.tags.BlockTags.DIRT)) soil.add(p);
                }
                SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(label + "Soil", start);
                long plantsStart = System.nanoTime();
                var cave = plan.air();
                var lush = SkyforgeClusterBiomeField.publish(plan.votes(), biomeUndo);
                if (candidateSites == null) {
                    candidateSites = new HashMap<>();
                    SkyforgeClusterCaveHabitat.collect(level, water, cave, plan.origins(), candidateSites);
                }
                var plants = SkyforgeClusterCaveHabitat.plan(level, cave, candidateSites, label);
                for (var entry : plants.entrySet()) {
                    var p = entry.getKey();
                    // Pre-carved air has no host entry in the late undo array.
                    if (early.containsKey(p)) written.putIfAbsent(p, level.getBlockState(p));
                    if (!cave.contains(p) || !level.getBlockState(p).isAir()
                            || !level.setBlock(p, entry.getValue(), FLAGS))
                        throw new IllegalStateException("Invalid cave decoration at " + p);
                    decorated.add(p);
                }
                SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(label + "Plants", plantsStart);
                long lushStart = System.nanoTime();
                long patchStart = SkyforgeRuntimePerformanceMetrics.start();
                var patches = SkyforgeClusterLushPatch.plan(level, cave, lush, p -> solid(level, lake, p)
                        && !SkyforgeNeoForge1211SurfaceStage.isSolidOwnedByOtherVolume(
                                volume.id(), p.getX(), p.getY(), p.getZ()).orElse(true));
                for (var entry : patches.entrySet()) {
                    var p = entry.getKey();
                    written.putIfAbsent(p, level.getBlockState(p));
                    if (!level.setBlock(p, entry.getValue(), FLAGS))
                        throw new IllegalStateException("Failed lush patch write at " + p);
                    if (cave.contains(p)) decorated.add(p);
                }
                SkyforgeRuntimePerformanceMetrics.recordSince("cluster.lushPatches", patchStart);
                SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(label + "Lush", lushStart);
                SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(label + "Habitat", start);
                return true;
            } catch (RuntimeException failure) {
                biomeUndo.forEach(SkyforgeClusterBiomeField.Change::restore);
                written.forEach((p, state) -> level.setBlock(p, state, FLAGS));
                // Undo patch overlays first, then restore the original host in reverse order.
                for (int i = saved - 1; i >= 0; i--) if (old[i] != null) level.setBlock(order[i], old[i], FLAGS);
                throw failure;
            }
        }
    }

    private static net.minecraft.world.level.chunk.LevelChunk loaded(ServerLevel level, BlockPos p) {
        return java.util.Objects.requireNonNull(level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4));
    }

    private static int terrainTop(ServerLevel level, BlockPos p) {
        var chunk = loaded(level, p);
        int top = chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                p.getX(), p.getZ());
        while (top > p.getY()) {
            var state = chunk.getBlockState(new BlockPos(p.getX(), top, p.getZ()));
            if (!state.is(net.minecraft.tags.BlockTags.LOGS)
                    && net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES
                            .isOpaque().test(state)) break;
            top--;
        }
        return top;
    }

    static boolean deepSoil(int top, int y) {
        return top - y >= 4;
    }

    void save(CompoundTag tag) {
        decorations.forEach((label, cells) -> tag.putLongArray(label + "CaveDecor", packed(cells)));
        pools.forEach((label, pool) -> {
            tag.putLongArray(label + "AquiferWater", packed(pool.water));
            tag.putLongArray(label + "AquiferHead", packed(pool.head));
        });
        openings.forEach((label, sky) -> tag.putLongArray(label + "Daylight",
                sky.stream().mapToLong(BlockPos::asLong).sorted().toArray()));
        passages.forEach((label, air) -> tag.putLongArray(label + "NativePassage",
                air.stream().mapToLong(BlockPos::asLong).sorted().toArray()));
    }

    void restore(CompoundTag tag, String label, SkyIslandWorldVolume volume, Set<Long> water) {
        long[] keys = tag.getLongArray(label + "NativePassage");
        if (keys.length == 0) return;
        if (!SkyforgeClusterSummits.hub())
            throw new IllegalStateException("Native passages outside cluster");
        var air = new HashSet<BlockPos>();
        for (long key : keys) {
            var p = BlockPos.of(key);
            if (!volume.bounds().contains(p.getX(), p.getY(), p.getZ()) || water.contains(key) || !air.add(p))
                throw new IllegalStateException("Invalid native passage cell " + p);
        }
        systems(air);
        var sky = new HashSet<BlockPos>();
        for (long key : tag.getLongArray(label + "Daylight")) {
            var p = BlockPos.of(key);
            if (water.contains(key) || air.contains(p) || !sky.add(p)
                    || SkyforgeClusterCave.buffered(p, q -> !air.contains(q)))
                throw new IllegalStateException("Invalid daylight cell " + p);
        }
        remember(label, air, sky, new SkyforgeClusterCaveShell.Protection(sky.isEmpty() ? Set.of() : air));
        var pool = new SkyforgeClusterAquifer();
        for (String suffix : java.util.List.of("AquiferWater", "AquiferHead")) {
            for (long key : tag.getLongArray(label + suffix)) {
                var p = BlockPos.of(key);
                if (!volume.bounds().contains(p.getX(), p.getY(), p.getZ()) || water.contains(key)
                        || air.contains(p) || sky.contains(p) || pool.water.contains(p)
                        || !(suffix.equals("AquiferWater") ? pool.water : pool.head).add(p))
                    throw new IllegalStateException("Invalid saved aquifer at " + p);
            }
        }
        int size = pool.water.size() + pool.head.size();
        pool.seal(air);
        if (pool.water.size() + pool.head.size() != size) throw new IllegalStateException("Invalid aquifer shell");
        rememberPool(label, pool);
        var decor = new HashSet<BlockPos>();
        for (long key : tag.getLongArray(label + "CaveDecor")) {
            var p = BlockPos.of(key);
            if ((!air.contains(p) && !pool.head.contains(p)) || !decor.add(p))
                throw new IllegalStateException("Invalid saved cave decoration at " + p);
        }
        decorations.put(label, decor);
        decor.forEach(this::protect);
    }

    private static long[] packed(Set<BlockPos> cells) {
        return cells.stream().mapToLong(BlockPos::asLong).sorted().toArray();
    }

    static int systems(Set<BlockPos> air) {
        return topology(air, null);
    }

    private static int topology(Set<BlockPos> air, String prefix) {
        var remaining = new LinkedHashSet<>(air);
        int count = 0, largest = 0, vertical = 0;
        while (!remaining.isEmpty()) {
            var patch = SkyforgeClusterProviderPassage.take(remaining, Integer.MAX_VALUE);
            count++;
            largest = Math.max(largest, patch.size());
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
            for (var p : patch) {
                low = Math.min(low, p.getY());
                high = Math.max(high, p.getY());
            }
            vertical = Math.max(vertical, high - low + 1);
            if (patch.size() < MIN_COMPONENT)
                throw new IllegalStateException("Invalid native passage network");
        }
        if (prefix != null) SkyforgeAutomatedAcceptanceHarness.record(Map.of(
                prefix + "Largest", largest, prefix + "Vertical", vertical));
        return count;
    }

    void compareAquifer(String label, SkyforgeClusterAquiferForecast prediction) {
        prediction.compare(label, pools.get(label), passages.get(label));
    }

    void verify(ServerLevel level, SkyforgeClusterLake lake, String label) {
        var air = passages.getOrDefault(label, Set.of());
        var sky = openings.getOrDefault(label, Set.of());
        if (air.isEmpty()) return;
        var checked = new HashSet<BlockPos>();
        var pool = pools.get(label);
        var decor = decorations.get(label);
        var cells = new HashSet<>(air);
        cells.addAll(pool.water);
        cells.addAll(pool.head);
        for (var p : cells) {
            if (!SkyforgeClusterCave.buffered(p, q -> {
                if (!checked.add(q)) return true;
                var chunk = level.getChunkSource().getChunkNow(q.getX() >> 4, q.getZ() >> 4);
                if (chunk == null || lake.contains(q)) return false;
                var state = chunk.getBlockState(q);
                if (pool.water.contains(q)) return state.is(Blocks.WATER) && state.getFluidState().isSource();
                if (decor.contains(q)) return SkyforgeClusterCaveHabitat.decoration(state)
                        && state.getFluidState().isEmpty() && state.canSurvive(level, q);
                return air.contains(q) || sky.contains(q) || pool.head.contains(q) ? state.isAir()
                        : state.getFluidState().isEmpty() && state.isCollisionShapeFullBlock(chunk, q);
            })) throw new IllegalStateException("Lost native passage shell at " + p);
        }
        checked.removeAll(cells);
        int dirt = 0;
        for (var p : checked) {
            if (!loaded(level, p).getBlockState(p).is(Blocks.DIRT) || lake.protectsBank(p)) continue;
            int top = terrainTop(level, p);
            if (!deepSoil(top, p.getY())) continue;
            for (var dir : net.minecraft.core.Direction.values()) {
                if (air.contains(p.relative(dir))) { dirt++; break; }
            }
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(label + "DeepDirtFaces", dirt));
        int lichen = 0, tips = 0, flowers = 0, hash = 1, vines = 0, ground = 0;
        int pillars = 0, rising = 0;
        var obstacles = new HashSet<BlockPos>();
        var moss = checked.stream().filter(p -> level.getBlockState(p).is(Blocks.MOSS_BLOCK)).toList();
        var witnesses = new HashMap<String, String>();
        for (var p : decor.stream().sorted().toList()) {
            var state = level.getBlockState(p);
            hash = 31 * hash + Long.hashCode(p.asLong());
            hash = 31 * hash + state.toString().hashCode();
            String type;
            if (state.is(Blocks.GLOW_LICHEN)) { lichen++; type = "Lichen"; }
            else if (state.is(Blocks.DRIPSTONE_BLOCK)) { pillars++; type = "Pillar"; obstacles.add(p); }
            else if (state.is(Blocks.POINTED_DRIPSTONE)) {
                tips++;
                obstacles.add(p);
                if (state.getValue(net.minecraft.world.level.block.PointedDripstoneBlock.TIP_DIRECTION)
                        == net.minecraft.core.Direction.UP) { rising++; type = "Rising"; }
                else type = "Dripstone";
            }
            else if (state.is(Blocks.SPORE_BLOSSOM)) { flowers++; type = "Blossom"; }
            else if (state.is(Blocks.CAVE_VINES) || state.is(Blocks.CAVE_VINES_PLANT)) {
                vines++; type = "Vines";
            } else { ground++; type = "Ground"; }
            witnesses.putIfAbsent(label + "Decor" + type + "At", p.toShortString());
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(label + "DecorLichen", lichen, label + "DecorDripstone",
                tips, label + "DecorBlossom", flowers, label + "DecorHash", hash));
        if (!witnesses.isEmpty()) SkyforgeAutomatedAcceptanceHarness.record(witnesses);
        var clear = new HashSet<>(air);
        clear.removeAll(obstacles);
        var walk = SkyforgeClusterCaveRoute.best(clear, obstacles);
        int steps = walk.start() == null ? 0 : SkyforgeClusterCaveRoute.distance(air, obstacles, walk.start(), walk.end());
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(label + "DecorPillars", pillars,
                label + "DecorRising", rising, label + "DecorWalk", steps));
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(label + "DecorMoss", moss.size(),
                label + "DecorMossHash", java.util.Arrays.hashCode(moss.stream().mapToLong(BlockPos::asLong).sorted().toArray()),
                label + "DecorVines", vines, label + "DecorGround", ground));
        var at = pool.water.stream().map(p -> p.above()).filter(p -> pool.head.contains(p) || air.contains(p))
                .min(BlockPos::compareTo);
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(label + "AquiferCells", pool.water.size(),
                label + "AquiferHead", pool.head.size(), label + "AquiferAt", at.map(BlockPos::toShortString).orElse("none"),
                label + "AquiferHash", java.util.Arrays.hashCode(packed(pool.water)),
                label + "AquiferHeadHash", java.util.Arrays.hashCode(packed(pool.head))));
        SkyforgeClusterGeology.verify(level, label, air, checked);
        var route = SkyforgeClusterCaveRoute.best(air);
        String prefix = label + "Passage";
        var exposed = new HashSet<BlockPos>();
        for (var p : air) if (sky.contains(p.above())) {
            var foot = p;
            while (air.contains(foot.below())) foot = foot.below();
            if (foot.getY() < p.getY()) exposed.add(foot);
        }
        var entry = SkyforgeClusterDaylight.find(air, exposed);
        if (label.equals("member1")) {
            var mouth = new BlockPos(-410, 276, 108);
            int reviewed = SkyforgeClusterCaveRoute.distance(air, obstacles, mouth, new BlockPos(-412, 285, 114));
            if (!exposed.contains(mouth) || reviewed < 1) throw new IllegalStateException("Lost reviewed entrance");
            SkyforgeAutomatedAcceptanceHarness.record(Map.of(prefix + "ReviewedWalk", reviewed));
        }
        if (entry != null) SkyforgeAutomatedAcceptanceHarness.record(Map.of(
                prefix + "Mouth", entry.mouth().toShortString(),
                prefix + "Inside", entry.inside().toShortString(), prefix + "EntryWalk", entry.steps()));
        if (route.start() == null) {
            SkyforgeAutomatedAcceptanceHarness.record(Map.of(prefix + "Cells", air.size(),
                    prefix + "Systems", topology(air, prefix), prefix + "Hash",
                    java.util.Arrays.hashCode(air.stream().mapToLong(BlockPos::asLong).sorted().toArray())));
            return;
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(prefix + "Cells", air.size(),
                prefix + "Systems", topology(air, prefix),
                prefix + "Walk", SkyforgeClusterCaveRoute.distance(air, route.start(), route.end()),
                prefix + "Start", route.start().toShortString(), prefix + "End", route.end().toShortString(),
                prefix + "Span", route.span(), prefix + "Floors", route.floorCells(),
                prefix + "Hash", java.util.Arrays.hashCode(air.stream().mapToLong(BlockPos::asLong).sorted().toArray())));
    }
}
