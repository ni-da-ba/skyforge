package io.github.nidaba.skyforge.neoforge1211;

import io.github.nidaba.skyforge.model.skyisland.SkyIslandVolumeDescriptor;
import io.github.nidaba.skyforge.recipes.skyisland.CompiledSkyIslandVolume;
import io.github.nidaba.skyforge.recipes.skyisland.EnrichedProviderMorphologySkyIslandVolumeRecipe;
import io.github.nidaba.skyforge.recipes.skyisland.MorphologyFamily;
import io.github.nidaba.skyforge.recipes.skyisland.ProviderMorphologyEnrichment;
import io.github.nidaba.skyforge.recipes.skyisland.SkyIslandMorphologyProviders;
import io.github.nidaba.skyforge.world.SkyIslandTerrainProfile;
import io.github.nidaba.skyforge.world.SkyIslandWorldCatalog;
import io.github.nidaba.skyforge.world.SkyIslandWorldVolume;
import io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId;
import io.github.nidaba.skyforge.world.WorldBounds;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Development-only proof that side-by-side exact volumes can consume native surface ecology. */
@EventBusSubscriber(modid = SkyforgeNeoForge1211Mod.MOD_ID)
final class SkyforgeNeoForge1211BiomePopulationDevRuntime {
    static final String ENABLE_PROPERTY = "skyforge.dev.biomePopulation";
    static final String UPPER_BIOME_PROPERTY = "skyforge.dev.biomePopulation.upperBiome";
    static final String PROVIDER_BIOME_PROPERTY = "skyforge.dev.biomePopulation.providerBiome";
    private static final String TECTONIC_COMBINED_REVIEW_PROPERTY =
            SkyforgeNeoForge1211DevRuntime.TECTONIC_BIOME_SURFACE_REVIEW_PROPERTY;
    private static final String ALPHA_CLUSTER_REVIEW_PROPERTY =
            SkyforgeNeoForge1211DevRuntime.ALPHA_CLUSTER_REVIEW_PROPERTY;
    static final String WAIT_FOR_CLIENT_PROPERTY = "skyforge.dev.biomePopulation.waitForRemoteClient";
    static final String CLIENT_RESULT_FILE_PROPERTY = "skyforge.dev.biomePopulation.clientResultFile";
    private static final String REOPEN_ACCEPTANCE_CASE = "sf-imp-0054-modded-biome-reopen";
    static final ResourceKey<Biome> UPPER_BIOME = configuredBiomeKey(
            System.getProperty(UPPER_BIOME_PROPERTY, "minecraft:taiga"));
    private static final long ROOT_SEED = 0x5346494d50303054L;
    private static final ChunkPos EXTERIOR_WITNESS_CHUNK = new ChunkPos(5, 0);

    private static ChunkPos exteriorWitnessChunk() {
        if (SkyforgeClusterSummits.hub()) return new ChunkPos(48, 48);
        return alphaClusterReview()
                ? new ChunkPos(24, 24)
                : Boolean.getBoolean(TECTONIC_COMBINED_REVIEW_PROPERTY)
                ? new ChunkPos(11, 0)
                : EXTERIOR_WITNESS_CHUNK;
    }
    private static final int PROVIDER_PREFLIGHT_QUART_STEP = 4;
    private static final int PROVIDER_PREFLIGHT_SAMPLES_PER_TICK = 128;
    private static final int VEGETATION_SCAN_HEIGHT = 40;
    private static final int MAXIMUM_ATTACHMENT_DEPTH = 24;
    private static final System.Logger LOGGER =
            System.getLogger(SkyforgeNeoForge1211BiomePopulationDevRuntime.class.getName());

    private static final Set<Long> scannedProofChunks = new HashSet<>();
    private static final Set<Long> protectedTrunks = java.util.concurrent.ConcurrentHashMap.newKeySet();

    static void recordProtectedTrunk(BlockPos pos) {
        if (alphaClusterReview()) protectedTrunks.add(pos.asLong());
    }

    private static void verifyProtectedTrunks(ServerLevel level) {
        // Pass the exact collision coordinates between acceptance JVMs outside the save.
        var positions = Path.of(System.getProperty(SkyforgeAutomatedAcceptanceHarness.RESULT_FILE_PROPERTY))
                .resolveSibling("protected-trunks.txt");
        try {
            if (REOPEN_ACCEPTANCE_CASE.equals(SkyforgeAutomatedAcceptanceHarness.caseId())) {
                for (var line : Files.readAllLines(positions)) protectedTrunks.add(Long.parseLong(line));
            } else {
                Files.createDirectories(positions.toAbsolutePath().getParent());
                Files.write(positions, protectedTrunks.stream().sorted().map(Object::toString).toList());
            }
        } catch (IOException failure) {
            throw new IllegalStateException("Could not exchange protected trunk evidence", failure);
        }
        for (long key : protectedTrunks) {
            var pos = BlockPos.of(key);
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null || !chunk.getBlockState(pos).is(BlockTags.LOGS)) {
                throw new IllegalStateException("Lost protected trunk at " + pos);
            }
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("protectedTrunkCells", protectedTrunks.size()));
    }
    private static final Set<Long> reviewBiomeChunksPending = new LinkedHashSet<>();
    private static final Set<Long> reviewCatchup = new LinkedHashSet<>();
    private static final int REVIEW_CHUNKS_PER_TICK = 2;
    private static final Set<ReviewPresentationKey> presentedReviewBiomeChunks = new HashSet<>();
    private static final Set<Integer> finishedSurfaceFields = new HashSet<>();
    private static final Set<Long> islandBiomeFieldCandidateProofChunks = new HashSet<>();
    private static final Set<Long> forestProofChunkKeys = new LinkedHashSet<>();
    private static final Set<Long> providerProofChunkKeys = new LinkedHashSet<>();
    private static final Set<Long> islandBiomeFieldChunkKeys = new LinkedHashSet<>();
    private static final Map<String, Integer> islandBiomeFieldColumnDistribution = new TreeMap<>();
    private static final Map<String, Integer> providerBiomeSourceColumnDistribution = new TreeMap<>();
    private static final Map<String, Integer> providerBiomePreflightDistribution = new TreeMap<>();
    private static int providerBiomePreflightSurfaceSamples;
    private static int providerBiomePreflightTargetSamples;
    private static int providerBiomeSourceFieldMismatches;
    private static String providerBiomeSourceClass = "not-sampled";
    private static List<String> providerBiomeSourcePossibleBiomes = List.of();
    private static final Set<Long> eligibleProofChunks = new HashSet<>();
    private static final Map<Long, BlockPos> providerSpawnCandidates = new TreeMap<>(chunkKeyOrder());
    private static List<ProviderBiomePreflightPoint> providerBiomePreflightPoints = List.of();
    private static List<Long> providerSpawnCandidateChunkKeys = List.of();
    private static int providerBiomePreflightCursor;
    private static int providerSpawnCandidateCursor;
    private static int providerBiomePreflightLastReportedPercent = -1;
    private static boolean providerBiomePreflightInitialized;
    private static boolean providerSpawnCandidateScanStarted;
    private static Aggregate lowerAggregate = new Aggregate();
    private static Aggregate upperAggregate = new Aggregate();
    private static SkyforgeNativeSurfacePopulationCoordinator surfaceEcologyCoordinator =
            new SkyforgeNativeSurfacePopulationCoordinator();
    private static AutoCloseable persistentBinding;
    private static boolean proofComplete;
    private static boolean acceptanceCompletionRequested;
    private static boolean providerWarmupPrepared;
    private static boolean warmupProofFootprintReconciled;
    private static BlockPos providerReviewSpawn;
    private static ResourceKey<Biome> upperIslandBiomeFieldSampleKey;

    // The review launcher survives a return to the title screen. Work keyed only by
    // chunk coordinates, including completed native phases, belongs to one server.
    @SubscribeEvent
    static synchronized void onClusterStopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
        if (!enabled() || !alphaClusterReview()) return;
        resetClusterWorld();
    }

    static synchronized void resetClusterWorld() {
        regionalClock = null;
        if (tickProfile != null) tickProfile.stopProbe();
        tickProfile = null;
        tickTiming = null;
        returnProof = null;
        connectedFinish = null;
        routeRandomTicks = null;
        firstApproach = null;
        preparedForecast = null;
        protectedTrunks.clear();
        for (var satellite : satellites) if (satellite.forecast != null) satellite.forecast.cancel();
        satellites.clear();
        scannedProofChunks.clear();
        reviewBiomeChunksPending.clear();
        reviewCatchup.clear();
        presentedReviewBiomeChunks.clear();
        finishedSurfaceFields.clear();
        islandBiomeFieldCandidateProofChunks.clear();
        forestProofChunkKeys.clear();
        providerProofChunkKeys.clear();
        islandBiomeFieldChunkKeys.clear();
        islandBiomeFieldColumnDistribution.clear();
        providerBiomeSourceColumnDistribution.clear();
        providerBiomePreflightDistribution.clear();
        providerBiomePreflightSurfaceSamples = 0;
        providerBiomePreflightTargetSamples = 0;
        providerBiomeSourceFieldMismatches = 0;
        providerBiomeSourceClass = "not-sampled";
        providerBiomeSourcePossibleBiomes = List.of();
        eligibleProofChunks.clear();
        providerSpawnCandidates.clear();
        providerBiomePreflightPoints = List.of();
        providerSpawnCandidateChunkKeys = List.of();
        providerBiomePreflightCursor = 0;
        providerSpawnCandidateCursor = 0;
        providerBiomePreflightLastReportedPercent = -1;
        providerBiomePreflightInitialized = false;
        providerSpawnCandidateScanStarted = false;
        lowerAggregate = new Aggregate();
        upperAggregate = new Aggregate();
        surfaceEcologyCoordinator = new SkyforgeNativeSurfacePopulationCoordinator();
        proofComplete = false;
        acceptanceCompletionRequested = false;
        providerWarmupPrepared = false;
        warmupProofFootprintReconciled = false;
        providerReviewSpawn = null;
        hubSpawnReady = false;
        upperIslandBiomeFieldSampleKey = null;
        SkyforgeNeoForge1211SurfaceStage.clearClusterGround();
    }

    /**
     * Finds every occupied surface chunk on both islands and locates a provider-biome spawn before
     * the acceptance harness warms the complete bounded specimen and native feature attachment margin.
     */
    @SubscribeEvent
    static synchronized void prepareProviderAcceptanceWarmup(ServerTickEvent.Pre event) {
        if (!enabled()
                || !Boolean.getBoolean(PROVIDER_BIOME_PROPERTY)
                || providerWarmupPrepared) {
            return;
        }
        ServerLevel level = event.getServer().overworld();
        if (level == null) {
            SkyforgeAutomatedAcceptanceHarness.fail(
                    event.getServer(), "SF-IMP-0054 provider-biome preflight has no Overworld");
            return;
        }

        // Non-Skyforge worlds have no owned ground. Reconciling them would retire
        // every loaded chunk as an old save and move the unrelated world's spawn.
        if (alphaClusterReview() && !(level.getChunkSource().getGenerator() instanceof SkyforgeNoiseBasedChunkGenerator)) {
            return;
        }
        try {
            requireTectonicProviderStack();
            if (!SkyforgeRuntimePerformanceMetrics.measure(
                    "cluster.biomePreflightBatch", () -> advanceProviderBiomeCandidates(level))) {
                return;
            }
            if (providerProofChunkKeys.isEmpty() || providerReviewSpawn == null) {
                SkyforgeAutomatedAcceptanceHarness.fail(
                    event.getServer(),
                    "SF-IMP-0054 island-biome preflight found no assignable provider-island surface: target="
                                + UPPER_BIOME.location()
                                + ", surfaceChunks=" + providerProofChunkKeys.size()
                                + ", sampledSurfacePoints=" + providerBiomePreflightSurfaceSamples
                                + ", providerBiomeSourceClass=" + providerBiomeSourceClass
                                + ", providerBiomeSourcePossibleBiomes=" + providerBiomeSourcePossibleBiomes);
                return;
            }

            Set<Long> islandChunkKeys = allProofChunkKeys();
            for (var s : satellites) {
                s.pending.addAll(s.keys);
                if (!s.staged()) islandChunkKeys.addAll(s.keys);
            }
            if (SkyforgeAutomatedAcceptanceHarness.serverMode()) {
                Set<Long> warmupChunkKeys = new LinkedHashSet<>(islandChunkKeys);
                addWarmupMargin(warmupChunkKeys, islandChunkKeys, 2);
                warmupChunkKeys.add(exteriorWitnessChunk().toLong());
                SkyforgeAutomatedAcceptanceHarness.installWarmupChunkKeys(warmupChunkKeys);
            }
            if (!SkyforgeClusterSummits.hub()) level.setDefaultSpawnPos(providerReviewSpawn, 0.0F);
            providerWarmupPrepared = true;
            if (alphaClusterReview() && !REOPEN_ACCEPTANCE_CASE.equals(SkyforgeAutomatedAcceptanceHarness.caseId())) {
                reviewCatchup.addAll(allProofChunkKeys());
            } else if (!SkyforgeAutomatedAcceptanceHarness.serverMode()) {
                reconcileLoadedInteractiveReviewChunks(level, islandChunkKeys, Integer.MAX_VALUE);
            }
            LOGGER.log(
                    System.Logger.Level.INFO,
                    "SF-IMP-0054 side-by-side preflight selected " + islandChunkKeys.size()
                            + " full-surface proof chunks (forest=" + forestProofChunkKeys.size()
                            + ", provider=" + providerProofChunkKeys.size() + ") for " + UPPER_BIOME.location()
                            + "; providerSurfaceSamples=" + providerBiomePreflightSurfaceSamples
                            + ", targetSurfaceSamples=" + providerBiomePreflightTargetSamples
                            + ", sourceDistribution=" + providerBiomePreflightDistribution
                            + ", proofChunks=" + providerProofChunkKeys
                            + ", reviewSpawn=" + providerReviewSpawn.toShortString()
                            + (SkyforgeAutomatedAcceptanceHarness.serverMode()
                                    ? ". The harness will warm both full island footprints, a two-chunk feature attachment margin, and the inter-island void witness."
                                    : ". The integrated review world will spawn on the provider island; explore west to compare the Forest island."));
        } catch (RuntimeException failure) {
            SkyforgeAutomatedAcceptanceHarness.fail(
                    event.getServer(),
                    "SF-IMP-0054 provider-biome source preflight failed: "
                            + failure.getClass().getSimpleName() + ": " + failure.getMessage());
        }
    }

    /**
     * Interactive worlds may generate their initial spawn chunks before provider preflight knows
     * which exact island chunks need the custom biome population pass. Reconcile only chunks
     * Minecraft already has loaded, then persist their owned biome cells. Future chunks continue
     * through the ordinary post-realization callback and are committed here once stable.
     */
    @SubscribeEvent
    static synchronized void serviceInteractiveReviewChunks(ServerTickEvent.Post event) {
        if (!enabled()
                || !alphaClusterReview()
                || !Boolean.getBoolean(PROVIDER_BIOME_PROPERTY)
                || !providerWarmupPrepared
                || SkyforgeAutomatedAcceptanceHarness.serverMode()) {
            return;
        }
        ServerLevel level = event.getServer().overworld();
        if (level != null) {
            reconcileLoadedInteractiveReviewChunks(level, reviewCatchup, REVIEW_CHUNKS_PER_TICK);
            serviceLoadedReviewBiomeChunks(level, REVIEW_CHUNKS_PER_TICK);
            serviceSatellites(level);
            if (SkyforgeClusterSummits.hub() && !hubSpawnReady && SkyforgeClusterLake.data(level).resolved("member0"))
                selectHubSpawn(level);
        }
    }

    private static boolean hubSpawnReady;

    private static void selectHubSpawn(ServerLevel level) {
        for (int radius = 0; radius <= 64; radius++) {
            for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
                if (Math.max(Math.abs(x), Math.abs(z)) != radius) continue;
                var chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                if (chunk == null) continue;
                int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                if (y < SkyforgeClusterSummits.water(0) || y + 2 >= chunk.getMaxBuildHeight()) continue;
                var floor = new BlockPos(x, y, z);
                var state = chunk.getBlockState(floor);
                if (!(state.is(BlockTags.DIRT) || state.is(BlockTags.BASE_STONE_OVERWORLD))
                        || !state.isCollisionShapeFullBlock(chunk, floor)
                        || !chunk.getBlockState(floor.above()).isAir()
                        || !chunk.getBlockState(floor.above(2)).isAir()) continue;
                providerReviewSpawn = floor.above();
                level.setDefaultSpawnPos(providerReviewSpawn, 0.0F);
                hubSpawnReady = true;
                SkyforgeAutomatedAcceptanceHarness.record(Map.of("hubDrySpawn", providerReviewSpawn.toShortString()));
                return;
            }
        }
    }

    private static void reconcileLoadedInteractiveReviewChunks(ServerLevel level, Set<Long> pending, int budget) {
        boolean expanded = SkyforgeClusterLandscape.expanded();
        boolean waitForBasin = SkyforgeClusterLake.enabled(level) && !(expanded
                ? landscapeReady(level, 1, UPPER_BIOME, providerProofChunkKeys) : prepareBasin(level));
        boolean waitForForest = SkyforgeClusterLake.enabled(level) && !(expanded
                ? landscapeReady(level, 0, Biomes.FOREST, forestProofChunkKeys) : prepareForest(level));
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        var iterator = pending.iterator();
        while (budget > 0 && iterator.hasNext()) {
            long chunkKey = iterator.next();
            if (waitForBasin && providerProofChunkKeys.contains(chunkKey)) continue;
            if (waitForForest && forestProofChunkKeys.contains(chunkKey)) continue;
            if (scannedProofChunks.contains(chunkKey)) {
                iterator.remove();
                continue;
            }
            ChunkPos chunkPos = new ChunkPos(chunkKey);
            LevelChunk chunk = level.getChunkSource().getChunkNow(chunkPos.x, chunkPos.z);
            if (chunk == null) {
                continue;
            }
            if (alphaClusterReview()) {
                // A saved chunk without a fresh snapshot must not be redecorated.
                if (SkyforgeNeoForge1211SurfaceStage.clusterGround(chunkPos).isEmpty()) {
                    iterator.remove();
                    continue;
                }
                if (!loadedFeatureMargin(level, chunkPos)) continue;
            }
            SkyforgeRuntimePerformanceMetrics.measure("cluster.catchup", () -> populate(level, chunk, generator));
            iterator.remove();
            budget--;
        }
    }

    private static boolean landscapeReady(ServerLevel level, int ordinal, ResourceKey<Biome> biome, Set<Long> keys) {
        var lake = SkyforgeClusterLake.data(level);
        if (lake.resolved("member" + ordinal)) return lake.passageReady(level, "member" + ordinal, keys);
        var member = new Satellite(catalog().volumes().get(ordinal), biome);
        member.keys.addAll(keys);
        return member.waterReady(level);
    }

    private static boolean prepareForest(ServerLevel level) {
        var lake = SkyforgeClusterLake.data(level);
        if (lake.forestResolved()) return true;
        if (lake.westSearch != null && !lake.westSearch.ready()) return false;
        if (lake.searchTick == level.getGameTime()) return false;
        var volume = catalog().volumes().get(0);
        var loaded = new ArrayList<LevelChunk>();
        for (long key : forestProofChunkKeys) {
            int x = ChunkPos.getX(key), z = ChunkPos.getZ(key);
            if (!SkyforgeClusterLake.inForestWindow(x, z)) continue;
            var chunk = level.getChunkSource().getChunkNow(x, z);
            if (chunk == null) return false;
            if (SkyforgeNeoForge1211SurfaceStage.clusterGround(chunk.getPos()).isEmpty()) {
                lake.installForest(level, null, null);
                return true;
            }
            loaded.add(chunk);
        }
        var audit = new SurfaceBiomeAudit(volume.id(), Biomes.FOREST);
        loaded.forEach(audit::collectGround);
        if (lake.westSearch == null) {
            lake.searchTick = level.getGameTime();
            lake.westSearch = new SkyforgeClusterWaterSurvey.Search(audit.water);
            return false;
        }
        var choice = SkyforgeRuntimePerformanceMetrics.measure("cluster.forestWater",
                () -> audit.water.finish(lake.westSearch, audit));
        lake.westSearch = null;
        if (choice != null) {
            for (var c : choice.columns()) {
                for (int y = c.floor() + 1; y <= choice.y(); y++) {
                    if (!volume.bounds().contains(c.x(), y, c.z())
                            || SkyforgeNeoForge1211SurfaceStage.isSolidOwnedByOtherVolume(
                                    volume.id(), c.x(), y, c.z()).orElse(true)) {
                        lake.installForest(level, null, null);
                        return true;
                    }
                }
            }
        }
        lake.installForest(level, choice, audit.water);
        if (choice != null && lake.hasForest()) {
            lake.feed(level, true, choice, audit.water, audit);
        }
        return true;
    }

    private static boolean prepareBasin(ServerLevel level) {
        var lake = SkyforgeClusterLake.data(level);
        if (!lake.placed()) {
            if (lake.searchTick != level.getGameTime()) prepareLake(level, lake);
            return false;
        }
        var volumes = catalog().volumes();
        var basin = volumes.get(1).id();
        return SkyforgeRuntimePerformanceMetrics.measure("cluster.cave", () ->
                lake.cave().advance(level, lake, basin, islandBiomeFieldResolver(volumes.get(0).id(), basin)));
    }

    private static boolean prepareLake(ServerLevel level, SkyforgeClusterLake lake) {
        if (lake.eastSearch != null && !lake.eastSearch.ready()) return false;
        var basin = catalog().volumes().get(1);
        var loaded = new ArrayList<LevelChunk>();
        for (long key : providerProofChunkKeys) {
            int x = ChunkPos.getX(key), z = ChunkPos.getZ(key);
            if (x < 23 || x > 28 || z < -4 || z > 2) continue;
            var chunk = level.getChunkSource().getChunkNow(x, z);
            if (chunk == null) return false;
            loaded.add(chunk);
        }
        var audit = new SurfaceBiomeAudit(basin.id(), UPPER_BIOME);
        loaded.forEach(audit::collectGround);
        if (lake.eastSearch == null) {
            lake.searchTick = level.getGameTime();
            lake.eastSearch = new SkyforgeClusterWaterSurvey.Search(audit.water);
            return false;
        }
        var choice = SkyforgeRuntimePerformanceMetrics.measure("cluster.basinWater",
                () -> audit.water.finish(lake.eastSearch, audit));
        lake.eastSearch = null;
        // The reviewed cave is coupled to this lake. Reject drift before writing.
        if (choice == null || choice.y() != SkyforgeClusterLake.Y) {
            if (!SkyforgeAutomatedAcceptanceHarness.serverMode()) return false;
            throw new IllegalStateException("Basin selection changed: "
                    + (choice == null ? "no pool" : choice.y() + " area " + choice.columns().size()));
        }
        var pool = choice.columns();
        for (var column : pool) {
            if (!basin.bounds().contains(column.x(), SkyforgeClusterLake.Y, column.z())) return false;
            for (int y = column.floor() + 1; y <= SkyforgeClusterLake.Y; y++) {
                if (SkyforgeNeoForge1211SurfaceStage.isSolidOwnedByOtherVolume(
                        basin.id(), column.x(), y, column.z()).orElse(true)) return false;
            }
        }
        boolean placed = lake.install(level, pool, audit.water);
        lake.searchTick = level.getGameTime();
        if (placed) lake.feed(level, false, choice, audit.water, audit);
        if (!placed && SkyforgeAutomatedAcceptanceHarness.serverMode()) {
            throw new IllegalStateException("Basin lake preflight rejected " + pool.size() + " columns");
        }
        return placed;
    }

    // Match the server fixture's feature margin without requesting any new chunks.
    private static boolean loadedFeatureMargin(ServerLevel level, ChunkPos origin) {
        for (int x = origin.x - 2; x <= origin.x + 2; x++) {
            for (int z = origin.z - 2; z <= origin.z + 2; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return true;
    }

    private static void serviceLoadedReviewBiomeChunks(ServerLevel level, int budget) {
        if (reviewBiomeChunksPending.isEmpty()) {
            return;
        }
        List<SkyIslandWorldVolume> volumes = catalog().volumes();
        if (volumes.size() != 2) {
            throw new IllegalStateException("SF-IMP-1526 biome review requires exactly two island volumes");
        }
        var resolver = islandBiomeFieldResolver(volumes.get(0).id(), volumes.get(1).id());
        for (long chunkKey : List.copyOf(reviewBiomeChunksPending)) {
            if (budget == 0) {
                break;
            }
            ChunkPos chunkPos = new ChunkPos(chunkKey);
            LevelChunk chunk = level.getChunkSource().getChunkNow(chunkPos.x, chunkPos.z);
            if (chunk == null || !scannedProofChunks.contains(chunkKey)) {
                continue;
            }
            if (forestProofChunkKeys.contains(chunkKey)) {
                persistReviewBiome(level, chunk, volumes.get(0), resolver);
            }
            if (providerProofChunkKeys.contains(chunkKey)) {
                persistReviewBiome(level, chunk, volumes.get(1), resolver);
            }
            reviewBiomeChunksPending.remove(chunkKey);
            budget--;
        }
    }

    private static final List<Satellite> satellites = new ArrayList<>();
    private static volatile SkyforgeClusterReturn returnProof;
    private static SkyforgeClusterDelivery connectedFinish;
    private static Integer routeRandomTicks;
    private static volatile SkyforgeClusterApproach firstApproach;
    private static volatile SkyforgeClusterWaterForecast preparedForecast;

    static SkyforgeClusterWaterTrial waterTrial() {
        var forecast = preparedForecast;
        return forecast == null ? null : forecast.trial();
    }

    static boolean earlyCaveFixture(SkyIslandWorldVolumeId owner) {
        return preparedForecast != null && owner.groupOrdinal() == 7
                && SkyforgeAutomatedAcceptanceHarness.serverMode() && SkyforgeAlphaClusterCatalog.regionalPairEnabled()
                && !REOPEN_ACCEPTANCE_CASE.equals(SkyforgeAutomatedAcceptanceHarness.caseId());
    }
    private static RegionalClock regionalClock;
    private static SkyforgeClusterTickProfile tickProfile;
    static boolean stageCaveSites(int ordinal) {
        return ordinal >= 5 && tickProfile != null && tickProfile.adaptive;
    }
    private static long tickStart;
    private static SkyforgeClusterTickProfile.Timing tickTiming;

    static void observeWaterTick(ServerLevel level) {
        if (tickProfile != null && level.getServer().isSameThread()) tickTiming.waterTick();
    }

    static void regionalStep(String name, long begin) {
        if (tickProfile != null) tickProfile.step(name, begin);
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.HIGHEST)
    static void startRegionalTick(ServerTickEvent.Pre event) {
        if (!SkyforgeAutomatedAcceptanceHarness.serverMode()) return;
        tickStart = System.nanoTime();
        if (SkyforgeAlphaClusterCatalog.regionalPairEnabled()) {
            if (tickTiming == null) tickTiming = new SkyforgeClusterTickProfile.Timing();
            tickTiming.begin(tickStart);
            if (tickProfile != null) tickProfile.openTick(tickStart);
        }
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    static void endRegionalTick(ServerTickEvent.Post event) {
        if (tickProfile != null && tickProfile.sample(tickStart, System.nanoTime(), tickTiming)) tickProfile = null;
    }

    private record RegionalClock(long start, int launch) {
        void mark(String phase) {
            SkyforgeAutomatedAcceptanceHarness.record(Map.of("regional" + phase + "Us",
                    (System.nanoTime() - start) / 1000));
        }
    }

    static MinecraftNativeSurfaceSnapshot takeForecastTile(SkyIslandWorldVolumeId owner,
            net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator generator,
            net.minecraft.world.level.levelgen.RandomState state, ChunkPos source) {
        var forecast = preparedForecast;
        return forecast == null ? null : forecast.take(owner, generator, state, source);
    }

    @SubscribeEvent
    static void observeReturn(net.neoforged.neoforge.event.level.ChunkEvent.Load event) {
        var approach = firstApproach;
        if (approach != null) approach.loaded(event);
        var proof = returnProof;
        if (proof != null) proof.loaded(event);
    }

    @SubscribeEvent
    static void observeDeparture(net.neoforged.neoforge.event.level.ChunkEvent.Unload event) {
        var proof = returnProof;
        if (proof != null) proof.unloaded(event);
        if (!SkyforgeAlphaClusterCatalog.regionalPairEnabled()
                || !(event.getLevel() instanceof ServerLevel level) || level != level.getServer().overworld()
                || !level.getServer().isSameThread()) return;
        long key = event.getChunk().getPos().toLong();
        for (var s : satellites) {
            var owner = s.volume.id();
            // Incomplete islands still need their exact ground for neighboring origins.
            if (!s.keys.contains(key) || !finishedSurfaceFields.contains(owner.groupOrdinal())) continue;
            boolean ground = SkyforgeNeoForge1211SurfaceStage.releaseFinishedGround(key, owner);
            int phases = surfaceEcologyCoordinator.releaseFinishedChunk(owner, key);
            if (proof != null) proof.released(key, ground, phases);
        }
    }

    private static boolean returnReady(ServerLevel level) {
        if (!SkyforgeAlphaClusterCatalog.regionalPairEnabled()) return true;
        if (returnProof == null) {
            if (tickProfile != null) tickProfile.closeTick();
            if (tickTiming != null) tickTiming.beforeAudit();
            long auditStart = System.nanoTime();
            var tickets = new LinkedHashSet<Long>();
            var owned = new LinkedHashSet<Long>();
            for (var s : satellites) if (s.staged()) {
                if (!REOPEN_ACCEPTANCE_CASE.equals(SkyforgeAutomatedAcceptanceHarness.caseId())) {
                    // Capture source-only evidence while the generator inputs still exist.
                    var audit = new SurfaceBiomeAudit(s.volume.id(), s.biome);
                    for (long key : s.keys.stream().sorted().toList())
                        audit.collectGround(Objects.requireNonNull(level.getChunkSource().getChunkNow(
                                ChunkPos.getX(key), ChunkPos.getZ(key))));
                    SkyforgeAutomatedAcceptanceHarness.record(audit.water.evidence(s.label));
                    SkyforgeAutomatedAcceptanceHarness.record(SkyforgeSurfaceComparison.evidence(s.label, audit.groundByChunk));
                    audit.recordOverlap(s.label);
                    if (s.aquiferForecast != null) s.aquiferForecast.compareShell(s.keys, s.label);
                    SkyforgeClusterGeology.audit(level, s.label, s.keys, false);
                }
                tickets.addAll(s.arrival);
                owned.addAll(s.keys);
            }
            returnProof = new SkyforgeClusterReturn(level, tickets, owned);
            regionalStep("ReturnAudit", auditStart);
        }
        if (SkyforgeClusterApproach.PROBE != null) {
            if (connectedFinish == null) {
                var target = satellites.stream().filter(s -> s.volume.id().groupOrdinal() == 7).findFirst().orElseThrow();
                connectedFinish = new SkyforgeClusterDelivery(level, target.keys);
            }
            if (!connectedFinish.advance(level)) return false;
            if (routeRandomTicks != null) {
                var rule = level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_RANDOMTICKING);
                rule.set(routeRandomTicks, level.getServer());
                if (rule.get() != routeRandomTicks) throw new IllegalStateException("Route random tick restore failed");
                SkyforgeAutomatedAcceptanceHarness.record(Map.of("connectedRandomTicksRestored", rule.get()));
                routeRandomTicks = null;
            }
        }
        return returnProof.advance();
    }

    private static final class Satellite {
        final SkyIslandWorldVolume volume;
        final ResourceKey<Biome> biome;
        final Set<Long> keys = new LinkedHashSet<>();
        final Set<Long> pending = new LinkedHashSet<>();
        final String label;
        SkyforgeClusterWaterSurvey.Search search;
        boolean resolved;
        private List<Long> arrival;
        private int requested;
        private long startTick;
        private boolean arrived;
        private final Set<SkyforgeClusterWaterSurvey.Fill> earlyWater = new HashSet<>();
        private int partialSamples;
        private SkyforgeClusterWaterPlan waterPlan;
        private java.util.concurrent.CompletableFuture<SkyforgeClusterWaterPlan.Prepared> waterGeometry;
        private int geometryWaitTicks;
        private SkyforgeClusterWaterForecast forecast;
        private SkyforgeClusterAquiferForecast aquiferForecast;
        private long demandNanos;

        private void startForecast(ServerLevel level) {
            if (forecast != null || keys.isEmpty()) throw new IllegalStateException("Invalid lookahead " + label);
            forecast = new SkyforgeClusterWaterForecast(level, volume, keys);
            tickProfile.track(forecast);
            forecast.advance();
        }
        private long captureNanos;

        private void captureWater(ServerLevel level) {
            long start = System.nanoTime();
            for (long key : keys) {
                if (waterPlan.contains(key)) continue;
                var chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
                if (chunk == null) continue;
                var tile = new SurfaceBiomeAudit(volume.id(), biome);
                tile.collectGround(chunk);
                if (tile.groundByChunk.isEmpty()) continue;
                waterPlan.capture(chunk.getPos(), chunk.getMinBuildHeight(), tile.water, tile);
            }
            captureNanos += System.nanoTime() - start;
        }

        // Observe only complete resident components. Keep no live chunks between ticks.
        private void samplePartialWater(ServerLevel level, int quarter) {
            var audit = new SurfaceBiomeAudit(volume.id(), biome);
            // Replay fixed west-to-east prefixes independently of the server's completion order.
            int limit = quarter == 0 ? keys.size() : keys.size() * quarter / 4;
            for (long key : arrival) {
                if (!keys.contains(key)) continue;
                var chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
                if (chunk != null) audit.collectGround(chunk);
                if (audit.groundByChunk.size() == limit) break;
            }
            int resident = audit.groundByChunk.size();
            if (resident == 0 || resident >= keys.size() || (quarter > 0 && resident != limit))
                throw new IllegalStateException("Invalid partial survey coverage " + resident);
            int y = SkyforgeClusterSummits.water(volume.id().groupOrdinal());
            var choice = audit.water.landscape(y, audit, true);
            earlyWater.addAll(choice.columns());
            String stage = quarter == 0 ? "approachWater" : "partialWater" + quarter;
            SkyforgeAutomatedAcceptanceHarness.record(Map.of(stage + "Resident", resident,
                    stage + "Columns", choice.columns().size()));
            partialSamples++;
        }

        boolean staged() {
            return SkyforgeAutomatedAcceptanceHarness.serverMode() && SkyforgeAlphaClusterCatalog.regionalPairEnabled()
                    && volume.id().groupOrdinal() >= 5;
        }

        boolean approach(ServerLevel level, boolean reopen) {
            if (!staged() || arrived) return true;
            int ordinal = volume.id().groupOrdinal();
            if (!reopen) {
                for (int i = 0; i < ordinal; i++) if (!finishedSurfaceFields.contains(i)) return false;
                if (ordinal == 5 && SkyforgeClusterApproach.PROBE != null) {
                    if (!SkyforgeClusterApproach.acknowledged("ready")) {
                        selectHubSpawn(level);
                        if (!hubSpawnReady) throw new IllegalStateException("No connected route spawn");
                        // The parked client can decay grass beneath trunks before the bed audit.
                        // Isolate random evolution only for this automated client comparison.
                        var rule = level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_RANDOMTICKING);
                        routeRandomTicks = rule.get();
                        rule.set(0, level.getServer());
                        SkyforgeClusterApproach.signal("ready");
                    }
                    if (!SkyforgeClusterApproach.acknowledged("joined")) return false;
                }
            }
            var source = level.getChunkSource();
            if (arrival == null) {
                if (keys.isEmpty()) throw new IllegalStateException("Empty arrival " + label);
                for (long k : keys) {
                    if (source.getChunkNow(ChunkPos.getX(k), ChunkPos.getZ(k)) != null)
                        throw new IllegalStateException("Destination already loaded " + label);
                }
                var footprint = new LinkedHashSet<>(keys);
                addWarmupMargin(footprint, keys, 2);
                // Sweep from the western edge. All requests are harness-only.
                arrival = footprint.stream().sorted(java.util.Comparator.comparingInt((Long k) -> ChunkPos.getX(k))
                        .thenComparingInt(k -> ChunkPos.getZ(k))).toList();
                startTick = level.getGameTime();
                if (!reopen) MinecraftNativeSurfaceSnapshot.auditCaches(label + "Before");
                if (!reopen && ordinal == 5) {
                    int launch = Integer.parseInt(System.getenv().getOrDefault("SF_FORECAST_START", "5"));
                    if (launch != 5 && launch != 6) throw new IllegalArgumentException("Invalid forecast start");
                    regionalClock = new RegionalClock(System.nanoTime(), launch);
                    tickProfile = new SkyforgeClusterTickProfile();
                    tickProfile.openTick(tickStart);
                    SkyforgeAutomatedAcceptanceHarness.record(Map.of("regionalLaunch", launch));
                }
                if (!reopen && ordinal == regionalClock.launch()) {
                    satellites.stream().filter(s -> s.volume.id().groupOrdinal() == 7)
                            .findFirst().orElseThrow().startForecast(level);
                }
                if (!reopen && ordinal < 7 && Boolean.parseBoolean(System.getenv("SF_AQUIFER_FORECAST")))
                    forecast = new SkyforgeClusterWaterForecast(level, volume, keys);
                if (!reopen && ordinal == 7) {
                    if (forecast == null) throw new IllegalStateException("Missing forecast at arrival");
                    demandNanos = System.nanoTime();
                    regionalClock.mark("Demand");
                }
            }
            if (ordinal < 7 && forecast != null) {
                // Diagnostic only. Finish before ticketing and retain normal provider cache behavior.
                if (!forecast.advance()) return false;
                aquiferForecast = forecast.takeShadow();
                forecast = null;
            }
            if (forecast != null && preparedForecast == null) {
                if (!forecast.advance()) return false;
                preparedForecast = forecast;
                forecast.recordLead(demandNanos);
                firstApproach = new SkyforgeClusterApproach(level, volume.id(), keys, demandNanos);
            }
            if (!reopen && ordinal == 7 && firstApproach != null) {
                tickProfile.approachTick();
                if (!firstApproach.advance()) return false;
                waterPlan = new SkyforgeClusterWaterPlan(SkyforgeClusterSummits.water(ordinal));
                captureWater(level);
                SkyforgeAutomatedAcceptanceHarness.record(Map.of("plannedWaterEarly", waterPlan.size()));
                samplePartialWater(level, 0);
                firstApproach = null;
            }
            int end = Math.min(requested + 8, arrival.size());
            while (requested < end)
                SkyforgeAutomatedAcceptanceHarness.requestArrival(level, new ChunkPos(arrival.get(requested++)));
            if (waterPlan != null && waterPlan.size() < keys.size()) captureWater(level);
            if (waterPlan != null && waterGeometry == null && waterPlan.size() == keys.size())
                waterGeometry = waterPlan.prepare();
            if (requested < arrival.size()) return false;
            for (long k : arrival)
                if (source.getChunkNow(ChunkPos.getX(k), ChunkPos.getZ(k)) == null) return false;
            SkyforgeAutomatedAcceptanceHarness.record(Map.of(label + "ArrivalCold", true,
                    label + "ArrivalTickets", requested, label + "ArrivalTicks", level.getGameTime() - startTick));
            if (!reopen) MinecraftNativeSurfaceSnapshot.auditCaches(label + "After");
            if (!reopen && ordinal == 7)
                for (int quarter = 1; quarter <= 3; quarter++) samplePartialWater(level, quarter);
            return arrived = true;
        }

        Satellite(SkyIslandWorldVolume volume, ResourceKey<Biome> biome) {
            this.volume = volume;
            this.biome = biome;
            this.label = "member" + volume.id().groupOrdinal();
        }

        boolean waterReady(ServerLevel level) {
            if (resolved) return true;
            if (!SkyforgeClusterLake.enabled(level)) return resolved = true;
            var lake = SkyforgeClusterLake.data(level);
            if (lake.resolved(label)) return resolved = lake.passageReady(level, label, keys);
            if (partialSamples > 0) {
                if (waterGeometry == null) throw new IllegalStateException("Incomplete water capture " + label);
                if (!waterGeometry.isDone()) {
                    geometryWaitTicks++;
                    return false;
                }
            }
            if (search != null && !search.ready()) return false;
            var descriptor = volume.compiledVolume().descriptor();
            int cx = (int) Math.floor(descriptor.centerX()) >> 4;
            int cz = (int) Math.floor(descriptor.centerZ()) >> 4;
            var audit = new SurfaceBiomeAudit(volume.id(), biome);
            boolean transfer = SkyforgeClusterLandscape.transfers(volume.id());
            for (long key : keys) {
                int x = ChunkPos.getX(key), z = ChunkPos.getZ(key);
                if (!transfer && (Math.abs(x - cx) > 4 || Math.abs(z - cz) > 4)) continue;
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) return false;
                if (SkyforgeNeoForge1211SurfaceStage.clusterGround(chunk.getPos()).isEmpty()) return resolved = true;
                audit.collectGround(chunk);
            }
            if (transfer) {
                int y = SkyforgeClusterLandscape.waterY((int) Math.round(descriptor.suspensionElevation()));
                // Preserve the reviewed Spine component as the control.
                var choice = audit.water.landscape(y, audit, SkyforgeClusterLandscape.expanded()
                        && !volume.id().groupIdentifier().equals("sf-imp-1526-spine"));
                SkyforgeClusterWaterPlan.Prepared geometry = null;
                if (partialSamples > 0) {
                    forecast.compare(choice, audit.water);
                    aquiferForecast = forecast.takeShadow();
                    preparedForecast = null;
                    forecast = null;
                    geometry = waterGeometry.join();
                    var planned = geometry.choice();
                    if (waterPlan.size() != keys.size() || !choice.equals(planned))
                        throw new IllegalStateException("Detached water mismatch " + label + " tiles=" + waterPlan.size()
                                + " planned=" + planned.columns().size() + " actual=" + choice.columns().size());
                    SkyforgeAutomatedAcceptanceHarness.record(Map.of("plannedWaterTiles", waterPlan.size(),
                            "plannedWaterColumns", planned.columns().size(), "plannedWaterCaptureUs", captureNanos / 1000,
                            "plannedWaterSelectUs", geometry.selectNanos() / 1000,
                            "plannedWaterGeometryUs", geometry.geometryNanos() / 1000,
                            "plannedWaterWaitTicks", geometryWaitTicks,
                            "plannedWaterBlocks", geometry.mask().size()));
                    waterGeometry = null;
                    waterPlan = null;
                    var complete = new HashSet<>(choice.columns());
                    if (!complete.containsAll(earlyWater))
                        throw new IllegalStateException("Partial water disagrees with complete survey for " + label);
                    SkyforgeAutomatedAcceptanceHarness.record(Map.of("partialWaterSamples", partialSamples,
                            "partialWaterConfirmed", earlyWater.size(), "partialWaterTotal", complete.size()));
                    earlyWater.clear();
                }
                long installStart = System.nanoTime();
                lake.installMember(level, volume, label, choice, audit.water, audit, biome, geometry);
                if (aquiferForecast != null) lake.traceAquifer(label, aquiferForecast);
                regionalStep(label + "Install", installStart);
                // The complete water transaction is now visible. Resume via
                // lake.resolved next tick without replaying the survey.
                if (tickProfile != null && tickProfile.adaptive && staged() && lake.resolved(label)) return false;
                return resolved = lake.passageReady(level, label, keys);
            }
            if (search == null) {
                search = new SkyforgeClusterWaterSurvey.Search(audit.water);
                return false;
            }
            var choice = audit.water.finish(search, audit);
            search = null;
            lake.installMember(level, volume, label, choice, audit.water, audit, biome, null);
            return resolved = true;
        }
    }

    private static boolean serviceSatellites(ServerLevel level) {
        // Observe completion even when population consumes this tick's entire budget.
        for (var s : satellites)
            if (s.forecast != null && s.arrival == null) s.forecast.advance();
        int budget = REVIEW_CHUNKS_PER_TICK;
        for (var s : satellites) {
            if (s.pending.isEmpty()) continue;
            long begin = s.staged() ? System.nanoTime() : 0;
            boolean alreadyArrived = s.arrived;
            boolean arrived = s.approach(level, false);
            if (tickProfile != null && s.staged()) tickProfile.step(s.label + "Arrival", begin);
            if (!arrived) continue;
            boolean timed = tickProfile != null && s.staged() && tickProfile.adaptive;
            // Finish the arrival checks before starting a fresh water survey.
            if (timed && !alreadyArrived) return false;
            boolean passageComplete = s.resolved;
            begin = tickProfile == null ? 0 : System.nanoTime();
            boolean ready = s.waterReady(level);
            if (tickProfile != null) tickProfile.subtotal(s.label + "WaterAndPassage", begin);
            if (!ready) continue;
            if (timed && !passageComplete) return false;
            int processed = 0;
            begin = tickProfile == null ? 0 : System.nanoTime();
            var it = s.pending.iterator();
            while (it.hasNext()) {
                var pos = new ChunkPos(it.next());
                var chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
                if (chunk == null || !loadedFeatureMargin(level, pos)) continue;
                if (SkyforgeNeoForge1211SurfaceStage.clusterGround(pos).isPresent()) {
                    SkyforgeExactVolumeBiomeResolver base = (id, x, y, z) -> {
                        if (!id.equals(s.volume.id())) throw new IllegalArgumentException("Cross-island feature");
                        return s.biome;
                    };
                    SkyforgeClusterOres.populate(level, SkyforgeNativeSurfacePopulationPlan.surfaceEcology(
                            s.volume.id(), base, MAXIMUM_ATTACHMENT_DEPTH), pos);
                    var resolver = SkyforgeClusterSummits.hub() && SkyforgeClusterBiomeField.varied(s.biome)
                            ? SkyforgeClusterBiomeField.uplands(
                                    SkyforgeNeoForge1211SurfaceStage.clusterGround(pos).orElseThrow(), chunk,
                                    s.biome, SkyforgeClusterLake.data(level).climate(level, s.volume.id().groupOrdinal()))
                            : base;
                    var plan = SkyforgeNativeSurfacePopulationPlan.surfaceEcology(s.volume.id(), resolver,
                            MAXIMUM_ATTACHMENT_DEPTH);
                    var result = surfaceEcologyCoordinator.populate(level, level.getChunkSource().getGenerator(), plan, pos);
                    if (result.phases().isEmpty() || result.phases().stream().anyMatch(phase ->
                            !phase.nativeResult().biomeKey().equals(resolver.resolve(s.volume.id(),
                                    phase.surface().x(), phase.surface().firstFreeY(), phase.surface().z())))) {
                        throw new IllegalStateException("Missing " + s.label + " ecology at " + pos);
                    }
                    persistReviewBiome(level, chunk, s.volume, resolver);
                }
                it.remove();
                processed++;
                if (timed ? SkyforgeClusterTickProfile.yieldPopulation(processed, System.nanoTime() - tickStart)
                        : --budget == 0) {
                    if (tickProfile != null) {
                        tickProfile.population(processed);
                        tickProfile.step(s.label + "Population", begin);
                    }
                    return false;
                }
            }
            if (tickProfile != null) {
                tickProfile.population(processed);
                tickProfile.step(s.label + "Population", begin);
                if (timed && processed > 0) return false;
            }
        }
        boolean done = satellites.stream().allMatch(s -> s.pending.isEmpty());
        if (SkyforgeClusterSummits.hub()) {
            var lake = SkyforgeClusterLake.data(level);
            if (java.util.Collections.disjoint(reviewCatchup, forestProofChunkKeys)
                    && java.util.Collections.disjoint(reviewBiomeChunksPending, forestProofChunkKeys))
                done &= finishMember(level, lake, 0, forestProofChunkKeys, Biomes.FOREST);
            if (java.util.Collections.disjoint(reviewCatchup, providerProofChunkKeys)
                    && java.util.Collections.disjoint(reviewBiomeChunksPending, providerProofChunkKeys))
                done &= finishMember(level, lake, 1, providerProofChunkKeys, UPPER_BIOME);
            for (var s : satellites) if (s.pending.isEmpty()) {
                long begin = tickProfile == null ? 0 : System.nanoTime();
                done &= finishMember(level, lake, s.volume.id().groupOrdinal(), s.keys, s.biome);
                if (tickProfile != null) tickProfile.step(s.label + "Finish", begin);
            }
        }
        return done;
    }

    private static boolean finishMember(ServerLevel level, SkyforgeClusterLake lake, int ordinal,
            Set<Long> keys, ResourceKey<Biome> base) {
        if (finishedSurfaceFields.contains(ordinal)) return true;
        boolean staged = tickProfile != null && tickProfile.adaptive && ordinal >= 5;
        var scan = staged ? tickProfile.scans.get(ordinal) : null;
        if (scan == null) {
            long begin = System.nanoTime();
            if (!lake.finishInteriors(level, ordinal, keys)) return false;
            if (staged) {
                regionalStep("member" + ordinal + "Interiors", begin);
                tickProfile.scans.put(ordinal, new SkyforgeClusterSurfaceReads.Scan(keys));
                return false;
            }
        }
        var owner = SkyforgeNeoForge1211DevRuntime.catalog().volumes().get(ordinal).id();
        if (keys.stream().noneMatch(k -> presentedReviewBiomeChunks.contains(new ReviewPresentationKey(owner, k))))
            return true;
        long begin = System.nanoTime();
        if (!SkyforgeClusterSurfaceReads.publish(level, owner, keys, base, scan)) {
            if (staged) regionalStep("member" + ordinal + "ZoomScan", begin);
            return false;
        }
        if (staged) {
            regionalStep("member" + ordinal + "Palette", begin);
            SkyforgeAutomatedAcceptanceHarness.record(Map.of("member" + ordinal + "ZoomBatches", scan.batches));
            tickProfile.scans.remove(ordinal);
        }
        if (SkyforgeAlphaClusterCatalog.regionalPairEnabled()) {
            int removed = 0;
            for (long key : keys) {
                var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(key)).orElse(null);
                if (ground == null || !ground.belongsTo(owner)) continue;
                for (long packed : ground.grassWrites) {
                    var p = BlockPos.of(packed);
                    var grass = net.minecraft.world.level.block.Blocks.TALL_GRASS;
                    var state = level.getBlockState(p);
                    if (!state.is(grass)) continue;
                    var half = net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF;
                    boolean upper = state.getValue(half)
                            == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER;
                    var other = level.getBlockState(upper ? p.below() : p.above());
                    if (other.is(grass) && state.getValue(half) != other.getValue(half)
                            && state.canSurvive(level, p)) continue;
                    if (!level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 18))
                        throw new IllegalStateException("Failed to remove orphan grass at " + p);
                    removed++;
                }
                ground.grassWrites.clear();
            }
            SkyforgeAutomatedAcceptanceHarness.record(Map.of("member" + ordinal + "OrphanGrass", removed));
        }
        finishedSurfaceFields.add(ordinal);
        if (tickProfile != null && ordinal == 7) tickProfile.finish();
        if (regionalClock != null && ordinal >= 5 && ordinal <= 7)
            regionalClock.mark("Finished" + ordinal);
        return true;
    }

    private static void verifySatellites(ServerLevel level) {
        if (SkyforgeClusterSummits.hub()) {
            boolean reopen = REOPEN_ACCEPTANCE_CASE.equals(SkyforgeAutomatedAcceptanceHarness.caseId());
            SkyforgeClusterSurfaceReads.audit(level, 0, forestProofChunkKeys, Biomes.FOREST);
            SkyforgeClusterSurfaceReads.audit(level, 1, providerProofChunkKeys, UPPER_BIOME);
            for (var s : satellites)
                SkyforgeClusterSurfaceReads.audit(level, s.volume.id().groupOrdinal(), s.keys, s.biome);
            SkyforgeClusterGeology.audit(level, "member0", forestProofChunkKeys, reopen);
            SkyforgeClusterGeology.audit(level, "member1", providerProofChunkKeys, reopen);
            for (var s : satellites) SkyforgeClusterGeology.audit(level, s.label, s.keys, reopen || s.staged());
        }
        for (var s : satellites) {
            var audit = new SurfaceBiomeAudit(s.volume.id(), s.biome);
            int logs = 0;
            long digest = 0xcbf29ce484222325L;
            for (long key : s.keys.stream().sorted().toList()) {
                var chunk = Objects.requireNonNull(level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key)));
                audit.sample(chunk);
                logs += scanClusterVegetation(chunk).logBlocks();
                digest = (digest ^ key) * 0x100000001b3L;
                for (var section : chunk.getSections()) {
                    for (int cell = 0; cell < 64; cell++) {
                        var biome = section.getNoiseBiome(cell & 3, cell >> 4, (cell >> 2) & 3);
                        digest = (digest ^ biome.unwrapKey().orElseThrow().location().toString().hashCode()) * 0x100000001b3L;
                    }
                }
            }
            SkyforgeAutomatedAcceptanceHarness.record(audit.heights.evidence(s.label));
            if (SkyforgeClusterSummits.hub()) audit.land.record(s.label + "InventoryLand");
            if (audit.upland) SkyforgeAutomatedAcceptanceHarness.record(Map.of(
                    s.label + "InventoryClimateChanges", audit.climateChanges,
                    s.label + "InventoryRegionalChanges", audit.regionalChanges,
                    s.label + "InventoryClimateHash", Long.toUnsignedString(audit.climateHash)));
            if (audit.upland && s.biome.equals(Biomes.MEADOW)) SkyforgeAutomatedAcceptanceHarness.record(Map.of(
                    s.label + "InventoryGroveRoots", audit.groveRoots,
                    s.label + "InventoryCherryHash", Long.toUnsignedString(audit.cherryHash),
                    s.label + "InventoryMeadowRoots", audit.meadowRoots));
            if (audit.upland && !s.biome.equals(Biomes.MEADOW)) SkyforgeAutomatedAcceptanceHarness.record(Map.of(
                    s.label + "InventoryRegionalRoots", audit.regionalRoots,
                    s.label + "InventoryMeadowBirch", audit.meadowBirch,
                    s.label + "InventoryOutsideRoots", audit.outsideRoots));
            if (!s.staged() && !REOPEN_ACCEPTANCE_CASE.equals(SkyforgeAutomatedAcceptanceHarness.caseId())) {
                SkyforgeAutomatedAcceptanceHarness.record(audit.water.evidence(s.label));
                SkyforgeAutomatedAcceptanceHarness.record(SkyforgeSurfaceComparison.evidence(s.label, audit.groundByChunk));
                audit.recordOverlap(s.label);
            }
            SkyforgeClusterLake.data(level).verifyMember(level, s.label, s.biome);
            if (s.aquiferForecast != null) {
                SkyforgeClusterLake.data(level).compareAquifer(s.label, s.aquiferForecast);
                s.aquiferForecast.stageTrial(level);
                s.aquiferForecast = null;
            }
            SkyforgeAutomatedAcceptanceHarness.record(Map.of(s.label + "Chunks", s.keys.size(),
                    s.label + "Logs", logs, s.label + "Biome", s.biome.location(),
                    s.label + "Height", s.volume.compiledVolume().descriptor().suspensionElevation(),
                    s.label + "Digest", Long.toUnsignedString(digest)));
        }
    }

    private static void persistReviewBiome(
            ServerLevel level,
            LevelChunk chunk,
            SkyIslandWorldVolume volume,
            SkyforgeExactVolumeBiomeResolver resolver) {
        ReviewPresentationKey key = new ReviewPresentationKey(volume.id(), chunk.getPos().toLong());
        if (presentedReviewBiomeChunks.contains(key)) {
            return;
        }
        var result = SkyforgeRuntimePerformanceMetrics.measure("cluster.persistBiome",
                () -> SkyforgePersistentBiomePresentationStage.presentDevelopmentReview(
                        level, chunk, volume.id(), volume.bounds(), resolver));
        presentedReviewBiomeChunks.add(key);
        LOGGER.log(
                System.Logger.Level.INFO,
                "SF-IMP-1526 STORED BIOME FIELD: volume=" + volume.id().path()
                        + ", chunk=" + chunk.getPos()
                        + ", biome=" + resolver.resolve(
                                volume.id(), chunk.getPos().getMiddleBlockX(),
                                chunk.getMinBuildHeight(), chunk.getPos().getMiddleBlockZ()).location()
                        + ", eligibleQuartCells=" + result.eligibleQuartCells()
                        + ", changedQuartCells=" + result.changedQuartCells()
                        + ", ambiguousQuartCells=" + result.ambiguousQuartCells());
    }

    @SubscribeEvent
    static synchronized void completeServerAcceptance(ServerTickEvent.Post event) {
        if (tickTiming != null) tickTiming.enterPost();
        if (!enabled()
                || !SkyforgeAutomatedAcceptanceHarness.serverMode()
                || acceptanceCompletionRequested) {
            return;
        }
        if (REOPEN_ACCEPTANCE_CASE.equals(SkyforgeAutomatedAcceptanceHarness.caseId())) {
            if (!SkyforgeAutomatedAcceptanceHarness.warmupComplete()) {
                return;
            }
            if (alphaClusterReview()) {
                for (var s : satellites) if (!s.approach(event.getServer().overworld(), true)) return;
                if (!returnReady(event.getServer().overworld())) return;
                verifyProtectedTrunks(event.getServer().overworld());
                SkyforgeClusterLake.data(event.getServer().overworld()).verify(event.getServer().overworld());
                verifySatellites(event.getServer().overworld());
                if (SkyforgeClusterSummits.hub()) {
                    var level = event.getServer().overworld();
                    if (Boolean.parseBoolean(System.getenv("SF_AQUIFER_FORECAST")))
                        SkyforgeClusterWaterCheckpoint.reopen(level);
                    var spawn = level.getSharedSpawnPos();
                    var chunk = level.getChunkSource().getChunkNow(spawn.getX() >> 4, spawn.getZ() >> 4);
                    if (Math.abs(spawn.getX()) > 64 || Math.abs(spawn.getZ()) > 64 || chunk == null
                            || !chunk.getBlockState(spawn.below()).isCollisionShapeFullBlock(chunk, spawn.below())
                            || !chunk.getBlockState(spawn).isAir() || !chunk.getBlockState(spawn.above()).isAir())
                        throw new IllegalStateException("Invalid persisted cluster spawn " + spawn);
                    SkyforgeAutomatedAcceptanceHarness.record(Map.of("hubDrySpawn", spawn.toShortString()));
                }
            }
            completePersistedReopenAcceptance(event.getServer().overworld());
            return;
        }
        if (!SkyforgeAutomatedAcceptanceHarness.warmupComplete()
                || !remoteClientJoinPassed()) {
            return;
        }
        if (!warmupProofFootprintReconciled) {
            if (alphaClusterReview()) {
                reconcileLoadedInteractiveReviewChunks(
                        event.getServer().overworld(), reviewCatchup, REVIEW_CHUNKS_PER_TICK);
                if (!reviewCatchup.isEmpty()) return;
            } else {
                reconcileWarmupProofFootprint(event.getServer().overworld());
            }
            warmupProofFootprintReconciled = true;
        }
        if (!proofComplete) {
            return;
        }
        if (alphaClusterReview()) {
            serviceLoadedReviewBiomeChunks(event.getServer().overworld(), REVIEW_CHUNKS_PER_TICK);
            if (!reviewBiomeChunksPending.isEmpty()) {
                return;
            }
            if (!serviceSatellites(event.getServer().overworld())) return;
            if (presentedReviewBiomeChunks.size() != allProofChunkKeys().size()
                    + satellites.stream().mapToInt(s -> s.keys.size()).sum()) {
                throw new IllegalStateException("Incomplete alpha cluster biome presentation");
            }
            if (!returnReady(event.getServer().overworld())) return;
            verifySatellites(event.getServer().overworld());
            if (SkyforgeClusterSummits.hub()) {
                selectHubSpawn(event.getServer().overworld());
                if (!hubSpawnReady) throw new IllegalStateException("No dry cluster anchor spawn");
            }
        }
        int exteriorNonAirBlocks = countExteriorWitnessNonAirBlocks(event.getServer().overworld());
        if (exteriorNonAirBlocks != 0) {
            SkyforgeAutomatedAcceptanceHarness.fail(
                    event.getServer(),
                    "void exterior witness chunk contained " + exteriorNonAirBlocks + " non-air blocks");
            return;
        }
        acceptanceCompletionRequested = true;
        if (alphaClusterReview()) {
            var level = event.getServer().overworld();
            verifyProtectedTrunks(level);
            SkyforgeClusterLake.data(level).verify(level);
            if (!SkyforgeClusterSummits.enabled()) SkyforgeClusterProviderCaveSurvey.cluster(level,
                    catalog().volumes().get(0).id(), catalog().volumes().get(1).id());
        }
        recordClusterBiomeDigest(event.getServer().overworld());
        SkyforgeAutomatedAcceptanceHarness.completeServerCase(
                event.getServer(),
                Map.ofEntries(
                        Map.entry("selectedUpperBiome", UPPER_BIOME.location()),
                        Map.entry("tectonicMorphologyPair",
                                alphaClusterReview()
                                        ? "planned-MASSIF/BASIN-varied-elevation"
                                        : Boolean.getBoolean(TECTONIC_COMBINED_REVIEW_PROPERTY)
                                                ? "MASSIF/BASIN" : "legacy-tableland"),
                        Map.entry("lowerIslandVolume", catalog().volumes().get(0).id().path()),
                        Map.entry("upperIslandVolume", catalog().volumes().get(1).id().path()),
                        Map.entry("islandBiomeField", UPPER_BIOME.location()),
                        Map.entry("tectonicLoaded", ModList.get().isLoaded("tectonic")),
                        Map.entry("lithostitchedLoaded", ModList.get().isLoaded("lithostitched")),
                        Map.entry("tectonicConfigVerified", tectonicConfigVerified()),
                        Map.entry("islandBiomeFieldMatchesPopulation", upperIslandBiomeFieldSampleKey != null
                                && upperAggregate.biomeCounts.containsKey(UPPER_BIOME.location())),
                        Map.entry("islandBiomeFieldColumnDistribution", islandBiomeFieldColumnDistribution.toString()),
                        Map.entry("providerBiomeSourceColumnDistribution", providerBiomeSourceColumnDistribution.toString()),
                        Map.entry("providerBiomeSourceFieldMismatches", providerBiomeSourceFieldMismatches),
                        Map.entry("providerBiomeSourceClass", providerBiomeSourceClass),
                        Map.entry("providerBiomeSourcePossibleBiomes", providerBiomeSourcePossibleBiomes.toString()),
                        Map.entry("providerBiomePreflightSurfaceSamples", providerBiomePreflightSurfaceSamples),
                        Map.entry("providerBiomePreflightTargetSamples", providerBiomePreflightTargetSamples),
                        Map.entry("providerBiomePreflightDistribution", providerBiomePreflightDistribution.toString()),
                        Map.entry("forestSurfaceChunks", forestProofChunkKeys.size()),
                        Map.entry("providerSurfaceChunks", providerProofChunkKeys.size()),
                        Map.entry("islandBiomeFieldChunks", islandBiomeFieldChunkKeys.size()),
                        Map.entry("forestPopulatedChunks", lowerAggregate.chunks),
                        Map.entry("providerPopulatedChunks", upperAggregate.chunks),
                        Map.entry("surfaceEcologyRoute", "VEGETAL_DECORATION/SURFACE_ECOLOGY"),
                        Map.entry("providerReviewSpawn", providerReviewSpawn == null
                                ? "disabled" : providerReviewSpawn.toShortString()),
                        Map.entry("scannedChunks", scannedProofChunks.size()),
                        Map.entry("providerBiomeCandidateChunks", islandBiomeFieldCandidateProofChunks.size()),
                        Map.entry("eligibleChunks", eligibleProofChunks.size()),
                        Map.entry("lowerBiomeDistribution", lowerAggregate.biomeCounts.toString()),
                        Map.entry("lowerSuccessfulFeatures", lowerAggregate.successfulFeatures),
                        Map.entry("lowerPersistentTreeEvidence", lowerAggregate.hasTreeEvidence()),
                        Map.entry("upperSuccessfulFeatures", upperAggregate.successfulFeatures),
                        Map.entry("upperPersistentTreeEvidence", upperAggregate.hasTreeEvidence()),
                        Map.entry("exteriorWitnessChunk", exteriorWitnessChunk()),
                        Map.entry("exteriorNonAirBlocks", exteriorNonAirBlocks)));
    }

    /**
     * Reopen verification reads the persisted proof footprint only. It deliberately does not invoke
     * the native population runner, so a same-world boot cannot reapply generation over saved edits.
     */
    private static void requireTectonicProviderStack() {
        if (!Boolean.getBoolean(PROVIDER_BIOME_PROPERTY)) {
            return;
        }
        if (!ModList.get().isLoaded("tectonic") || !ModList.get().isLoaded("lithostitched")) {
            throw new IllegalStateException("combined provider/ecology specimen requires pinned Tectonic and Lithostitched mods");
        }
        if (!tectonicConfigVerified()) {
            throw new IllegalStateException("combined provider/ecology specimen lacks the pinned Tectonic treatment config");
        }
    }

    private static boolean tectonicConfigVerified() {
        Path config = FMLPaths.CONFIGDIR.get().resolve("tectonic.json");
        try {
            if (!Files.isRegularFile(config)) {
                return false;
            }
            String json = Files.readString(config);
            return json.contains("\"vertical_scale\": 2.0")
                    && json.contains("\"elevation_boost\": 2.0")
                    && json.contains("\"ultrasmooth\": true");
        } catch (IOException failure) {
            throw new IllegalStateException("could not inspect the Tectonic integration config", failure);
        }
    }

    private static void completePersistedReopenAcceptance(ServerLevel level) {
        List<SkyIslandWorldVolume> volumes = catalog().volumes();
        if (volumes.size() != 2) {
            SkyforgeAutomatedAcceptanceHarness.fail(
                    level.getServer(),
                    "SF-IMP-0054 reopen requires exactly two side-by-side proof volumes");
            return;
        }
        int scannedChunks = 0;
        int lowerLogBlocks = 0;
        int lowerLeafBlocks = 0;
        int upperLogBlocks = 0;
        int upperLeafBlocks = 0;
        int lowerLogChunks = 0;
        int upperLogChunks = 0;

        List<Long> proofChunkKeys = proofChunkKeysForReopen();
        for (long chunkKey : proofChunkKeys) {
            int chunkX = ChunkPos.getX(chunkKey);
            int chunkZ = ChunkPos.getZ(chunkKey);
            ChunkPos chunkPos = new ChunkPos(chunkX, chunkZ);
            var loadedChunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
            if (loadedChunk == null) {
                SkyforgeAutomatedAcceptanceHarness.fail(
                        level.getServer(),
                        "SF-IMP-0054 reopen proof chunk was not loaded: " + chunkPos);
                return;
            }
            scannedChunks++;
            boolean forestIsland = forestProofChunkKeys.contains(chunkKey);
            boolean providerIsland = providerProofChunkKeys.contains(chunkKey);
            if (forestIsland == providerIsland) {
                SkyforgeAutomatedAcceptanceHarness.fail(
                        level.getServer(), "SF-IMP-0054 reopen chunk is ambiguously owned: " + chunkPos);
                return;
            }
            SkyIslandWorldVolumeId volumeId = forestIsland ? volumes.get(0).id() : volumes.get(1).id();
            var surface = SkyforgeNativeSurfacePopulationCoordinator.findSurface(level, volumeId, chunkPos);
            if (surface.isEmpty()) {
                SkyforgeAutomatedAcceptanceHarness.fail(
                        level.getServer(), "SF-IMP-0054 reopen lost owned surface in " + chunkPos);
                return;
            }
            VegetationEvidence vegetation = scanVegetation(
                    level, loadedChunk, surface.orElseThrow().firstFreeY());
            if (forestIsland) {
                lowerLogBlocks += vegetation.logBlocks();
                lowerLeafBlocks += vegetation.leafBlocks();
                if (vegetation.logBlocks() > 0) lowerLogChunks++;
            } else {
                upperLogBlocks += vegetation.logBlocks();
                upperLeafBlocks += vegetation.leafBlocks();
                if (vegetation.logBlocks() > 0) upperLogChunks++;
            }
        }

        boolean lowerTreeEvidence = lowerLogBlocks > 0 && lowerLeafBlocks > 0;
        boolean upperTreeEvidence = upperLogBlocks > 0 && upperLeafBlocks > 0;
        // This fixed cluster normally reopens with trunks in 96 of 133 Forest chunks.
        // A handful of decorated chunks is insufficient evidence of island coverage.
        if (alphaClusterReview() && lowerLogChunks * 2 < forestProofChunkKeys.size()) {
            SkyforgeAutomatedAcceptanceHarness.fail(level.getServer(),
                    "Forest trunk coverage below half the review footprint: " + lowerLogChunks
                            + "/" + forestProofChunkKeys.size());
            return;
        }
        if (scannedChunks != forestProofChunkKeys.size() + providerProofChunkKeys.size()
                || !lowerTreeEvidence || !upperTreeEvidence) {
            SkyforgeAutomatedAcceptanceHarness.fail(
                    level.getServer(),
                    "SF-IMP-0054 reopen lost persisted full-surface vegetation evidence: scanned="
                            + scannedChunks + ", forestChunks=" + forestProofChunkKeys.size()
                            + ", providerChunks=" + providerProofChunkKeys.size() + ", lowerLogs=" + lowerLogBlocks
                            + ", lowerLeaves=" + lowerLeafBlocks + ", upperLogs=" + upperLogBlocks
                            + ", upperLeaves=" + upperLeafBlocks);
            return;
        }

        int exteriorNonAirBlocks = countExteriorWitnessNonAirBlocks(level);
        if (exteriorNonAirBlocks != 0) {
            SkyforgeAutomatedAcceptanceHarness.fail(
                    level.getServer(),
                    "void exterior witness chunk contained " + exteriorNonAirBlocks + " non-air blocks after reopen");
            return;
        }

        acceptanceCompletionRequested = true;
        recordClusterBiomeDigest(level);
        SkyforgeAutomatedAcceptanceHarness.completeServerCase(
                level.getServer(),
                Map.ofEntries(
                        Map.entry("selectedUpperBiome", UPPER_BIOME.location()),
                        Map.entry("tectonicMorphologyPair",
                                alphaClusterReview()
                                        ? "planned-MASSIF/BASIN-varied-elevation"
                                        : Boolean.getBoolean(TECTONIC_COMBINED_REVIEW_PROPERTY)
                                                ? "MASSIF/BASIN" : "legacy-tableland"),
                        Map.entry("lowerIslandVolume", catalog().volumes().get(0).id().path()),
                        Map.entry("upperIslandVolume", catalog().volumes().get(1).id().path()),
                        Map.entry("islandBiomeField", UPPER_BIOME.location()),
                        Map.entry("tectonicLoaded", ModList.get().isLoaded("tectonic")),
                        Map.entry("lithostitchedLoaded", ModList.get().isLoaded("lithostitched")),
                        Map.entry("tectonicConfigVerified", tectonicConfigVerified()),
                        Map.entry("scannedChunks", scannedChunks),
                        Map.entry("forestSurfaceChunks", forestProofChunkKeys.size()),
                        Map.entry("providerSurfaceChunks", providerProofChunkKeys.size()),
                        Map.entry("islandBiomeFieldChunks", islandBiomeFieldChunkKeys.size()),
                        Map.entry("lowerPersistentTreeEvidence", lowerTreeEvidence),
                        Map.entry("lowerLogBlocks", lowerLogBlocks),
                        Map.entry("lowerLogChunks", lowerLogChunks),
                        Map.entry("lowerLeafBlocks", lowerLeafBlocks),
                        Map.entry("upperPersistentTreeEvidence", upperTreeEvidence),
                        Map.entry("upperLogBlocks", upperLogBlocks),
                        Map.entry("upperLogChunks", upperLogChunks),
                        Map.entry("upperLeafBlocks", upperLeafBlocks),
                        Map.entry("generationReapplied", false),
                        Map.entry("exteriorWitnessChunk", exteriorWitnessChunk()),
                        Map.entry("exteriorNonAirBlocks", exteriorNonAirBlocks)));
    }

    // Compare the actual stored quart palettes across boots, including unmodified sky cells.
    private static void recordClusterBiomeDigest(ServerLevel level) {
        if (!alphaClusterReview()) {
            return;
        }
        long digest = 0xcbf29ce484222325L;
        var volumes = catalog().volumes();
        var forest = new SurfaceBiomeAudit(volumes.get(0).id(), Biomes.FOREST);
        var shrubland = new SurfaceBiomeAudit(volumes.get(1).id(), UPPER_BIOME);
        for (long key : allProofChunkKeys().stream().sorted(chunkKeyOrder()).toList()) {
            LevelChunk chunk = Objects.requireNonNull(
                    level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key)),
                    "missing cluster chunk during biome verification");
            (forestProofChunkKeys.contains(key) ? forest : shrubland).sample(chunk);
            digest = (digest ^ key) * 0x100000001b3L;
            for (var section : chunk.getSections()) {
                for (int cell = 0; cell < 64; cell++) {
                    var biome = section.getNoiseBiome(cell & 3, cell >> 4, (cell >> 2) & 3);
                    String id = biome.unwrapKey().orElseThrow().location().toString();
                    digest = (digest ^ id.hashCode()) * 0x100000001b3L;
                }
            }
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("clusterBiomeDigest", Long.toUnsignedString(digest)));
        forest.record("forest");
        shrubland.record("shrubland");
        if (SkyforgeClusterSummits.hub()) {
            forest.land.record("member0InventoryLand");
            shrubland.land.record("member1InventoryLand");
        }
    }

    // Inspect actual exposed ground after decoration, independent of the authored height.
    // These are stored biome cells, before Minecraft's biome zoom at the player's position.
    private static final class SurfaceBiomeAudit implements SkyforgeClusterWaterSurvey.Terrain {
        private final SkyforgeClusterBiomeInventory land = new SkyforgeClusterBiomeInventory();
        private final Map<Long, LevelChunk> surveyed = new java.util.HashMap<>();
        private final Map<Long, SkyforgeClusterGround> groundByChunk = new java.util.HashMap<>();
        private final SkyIslandWorldVolumeId owner;
        private final ResourceKey<Biome> expected;
        private final boolean upland;
        private final int datum;
        private int climateChanges;
        private int regionalChanges;
        private long climateHash = 0xcbf29ce484222325L;
        private int groveRoots, meadowRoots;
        private long cherryHash = 0xcbf29ce484222325L;
        private int regionalRoots, outsideRoots, meadowBirch;

        // A birch log alone cannot distinguish the birch forest from the rare meadow tree.
        // Require the active meadow selector to include the native birch placement.
        private static boolean meadowOffersBirch(net.minecraft.core.Holder<Biome> biome) {
            if (!biome.is(Biomes.MEADOW)) return false;
            var steps = biome.value().getGenerationSettings().features();
            int vegetation = net.minecraft.world.level.levelgen.GenerationStep.Decoration.VEGETAL_DECORATION.ordinal();
            if (steps.size() <= vegetation) return false;
            for (var feature : steps.get(vegetation)) {
                if (feature.is(net.minecraft.data.worldgen.placement.VegetationPlacements.TREES_MEADOW)
                        && feature.value().feature().value().config() instanceof
                                net.minecraft.world.level.levelgen.feature.configurations.RandomFeatureConfiguration selector
                        && selector.defaultFeature.is(net.minecraft.data.worldgen.placement.TreePlacements.SUPER_BIRCH_BEES))
                    return true;
            }
            return false;
        }
        private final SkyforgeSurfaceHeightAudit heights = new SkyforgeSurfaceHeightAudit();
        private final SkyforgeClusterWaterSurvey water = new SkyforgeClusterWaterSurvey();
        private int logColumnsAtSurface;
        private int logColumnsBelowSurface;
        private int logColumnsAboveSurface;

        SurfaceBiomeAudit(SkyIslandWorldVolumeId owner, ResourceKey<Biome> expected) {
            this.owner = owner;
            this.expected = expected;
            upland = SkyforgeClusterSummits.hub() && SkyforgeClusterBiomeField.varied(expected);
            datum = upland ? SkyforgeClusterSummits.water(owner.groupOrdinal()) : 0;
        }

        void collectGround(LevelChunk chunk) {
            SkyforgeNeoForge1211SurfaceStage.clusterGround(chunk.getPos())
                    .ifPresent(ground -> {
                        ground.survey(owner, water);
                        surveyed.put(chunk.getPos().toLong(), chunk);
                        groundByChunk.put(chunk.getPos().toLong(), ground);
                    });
        }

        void sample(LevelChunk chunk) {
            var climate = upland && chunk.getLevel() instanceof ServerLevel server
                    ? SkyforgeClusterLake.data(server).climate(server, owner.groupOrdinal()) : null;
            // Check actual blocks on both boots, including pairs spanning section boundaries.
            var grass = net.minecraft.world.level.block.Blocks.GRASS_BLOCK;
            var cursor = new BlockPos.MutableBlockPos();
            for (int i = 0; i < chunk.getSections().length; i++) {
                var section = chunk.getSections()[i];
                var witness = expected.equals(Biomes.TAIGA) ? net.minecraft.world.level.block.Blocks.BIRCH_LOG
                        : expected.equals(Biomes.BIRCH_FOREST) ? net.minecraft.world.level.block.Blocks.OAK_LOG
                        : net.minecraft.world.level.block.Blocks.CHERRY_LOG;
                boolean grove = upland && expected.equals(Biomes.MEADOW);
                var nest = net.minecraft.world.level.block.Blocks.BEE_NEST;
                if (!section.maybeHas(state -> state.is(grass) || (upland && state.is(witness))
                        || (grove && state.is(nest)))) continue;
                for (int y = 0; y < 16; y++) {
                    for (int column = 0; column < 256; column++) {
                        int x = column & 15, z = column >> 4;
                        var block = section.getBlockState(x, y, z);
                        if (grove && (block.is(witness) || block.is(nest))) {
                            long key = BlockPos.asLong(chunk.getPos().getMinBlockX() + x,
                                    chunk.getMinBuildHeight() + i * 16 + y, chunk.getPos().getMinBlockZ() + z);
                            cherryHash = ((cherryHash ^ key) * 0x100000001b3L ^ (block.is(nest) ? 2 : 1))
                                    * 0x100000001b3L;
                        }
                        if (upland && block.is(witness)) {
                            cursor.set(chunk.getPos().getMinBlockX() + x, chunk.getMinBuildHeight() + i * 16 + y,
                                    chunk.getPos().getMinBlockZ() + z);
                            if (chunk.getBlockState(cursor.below()).is(BlockTags.DIRT)) {
                                var local = chunk.getNoiseBiome(cursor.getX() >> 2, cursor.getY() >> 2, cursor.getZ() >> 2);
                                if (!expected.equals(Biomes.MEADOW)) {
                                    if (local.is(expected.equals(Biomes.TAIGA) ? Biomes.BIRCH_FOREST : Biomes.FLOWER_FOREST))
                                        regionalRoots++;
                                    else if (expected.equals(Biomes.TAIGA) && meadowOffersBirch(local))
                                        meadowBirch++;
                                    else {
                                        outsideRoots++;
                                        SkyforgeAutomatedAcceptanceHarness.record(Map.of(
                                                "member" + owner.groupOrdinal() + "InventoryOutsideAt",
                                                cursor.toShortString() + " " + local.unwrapKey().orElseThrow().location()));
                                    }
                                } else if (local.is(Biomes.CHERRY_GROVE)) groveRoots++;
                                else meadowRoots++;
                            }
                        }
                        if (!block.is(grass)) continue;
                        cursor.set(chunk.getPos().getMinBlockX() + x, chunk.getMinBuildHeight() + i * 16 + y + 1,
                                chunk.getPos().getMinBlockZ() + z);
                        if (chunk.getBlockState(cursor).is(grass)) {
                            throw new IllegalStateException("Stacked grass at " + cursor);
                        }
                    }
                }
            }
            collectGround(chunk);
            SkyforgeNeoForge1211SurfaceStage.clusterGround(chunk.getPos())
                    .ifPresent(ground -> sampleLogBases(chunk, ground));
            var pos = new BlockPos.MutableBlockPos();
            for (int x = chunk.getPos().getMinBlockX() + 2; x <= chunk.getPos().getMaxBlockX(); x += 4) {
                for (int z = chunk.getPos().getMinBlockZ() + 2; z <= chunk.getPos().getMaxBlockZ(); z += 4) {
                    int ground = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                    if (ground < chunk.getMinBuildHeight() || ground + 1 >= chunk.getMaxBuildHeight()) {
                        continue;
                    }
                    var state = chunk.getBlockState(pos.set(x, ground, z));
                    if (!state.is(BlockTags.DIRT) && !state.is(BlockTags.BASE_STONE_OVERWORLD)) {
                        continue;
                    }
                    var stored = chunk.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(ground + 1),
                            QuartPos.fromBlock(z));
                    if (SkyforgeClusterSummits.hub()) land.observe(stored);
                    var selected = expected;
                    if (upland) {
                        var site = Objects.requireNonNull(climate).site(x >> 2, z >> 2);
                        selected = site.select(expected, ground - datum);
                        var neutral = new SkyforgeClusterClimate.Site(0, 0, site.exposure(), site.river());
                        if (!selected.equals(neutral.select(expected, ground - datum))) climateChanges++;
                        if (owner.groupOrdinal() >= 5 && !selected.equals(
                                climate.westControl(x >> 2, z >> 2, site).select(expected, ground - datum)))
                            regionalChanges++;
                        climateHash = (climateHash ^ site.hashCode()) * 0x100000001b3L;
                    }
                    boolean matches = stored.is(selected);
                    if (!matches && upland) {
                        var mask = SkyforgeNeoForge1211SurfaceStage.clusterGround(chunk.getPos());
                        LOGGER.log(System.Logger.Level.WARNING, "Upland mismatch " + pos.toShortString()
                                + " stored=" + stored.unwrapKey().orElseThrow().location()
                                + " mask=" + mask.map(g -> g.quartCenterTop(((pos.getX() & 15) >> 2)
                                        + (pos.getZ() & 12))).orElse(Integer.MIN_VALUE));
                    }
                    var claim = SkyforgeNeoForge1211SurfaceStage.queryBaseHeightClaim(
                            owner, x, z, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                            chunk.getMinBuildHeight(), chunk.getHeight());
                    heights.observe(ground + 1, claim.map(MinecraftSkyforgeHeightClaim::height), matches);
                }
            }
        }

        // Lowest log in each X/Z column, including branches. Elevated branches
        // are normal, so only the surface category is a positive rooting signal.
        private void sampleLogBases(LevelChunk chunk, SkyforgeClusterGround ground) {
            var seen = new java.util.BitSet(256);
            for (int i = 0; i < chunk.getSections().length; i++) {
                var section = chunk.getSections()[i];
                if (section.hasOnlyAir() || !section.maybeHas(state -> state.is(BlockTags.LOGS))) continue;
                for (int y = 0; y < 16; y++) {
                    for (int column = 0; column < 256; column++) {
                        if (seen.get(column)) continue;
                        int x = column & 15;
                        int z = column >> 4;
                        if (!section.getBlockState(x, y, z).is(BlockTags.LOGS)) continue;
                        seen.set(column);
                        var firstFree = ground.firstFree(owner, chunk.getPos().getMinBlockX() + x,
                                chunk.getPos().getMinBlockZ() + z, chunk.getMinBuildHeight(), chunk.getHeight());
                        if (firstFree.isEmpty()) continue;
                        int delta = chunk.getSectionYFromSectionIndex(i) * 16 + y - firstFree.getAsInt();
                        if (delta == 0) logColumnsAtSurface++;
                        else if (delta < 0) logColumnsBelowSurface++;
                        else logColumnsAboveSurface++;
                    }
                }
            }
        }

        @Override
        public boolean barrier(int x, int y, int z) {
            long key = ChunkPos.asLong(x >> 4, z >> 4);
            var ground = groundByChunk.get(key);
            var pos = new BlockPos(x, y, z);
            if (ground == null || !ground.owns(owner, pos)) return false;
            var chunk = surveyed.get(key);
            var state = chunk.getBlockState(pos);
            return state.getFluidState().isEmpty()
                    && !(state.getBlock() instanceof net.minecraft.world.level.block.FallingBlock)
                    && state.isCollisionShapeFullBlock(chunk, pos);
        }

        @Override
        public boolean vegetation(int x, int y, int z) {
            var chunk = surveyed.get(ChunkPos.asLong(x >> 4, z >> 4));
            if (chunk == null) return false;
            var state = chunk.getBlockState(new BlockPos(x, y, z));
            return state.getFluidState().isEmpty() && (state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES)
                    || state.getBlock() instanceof net.minecraft.world.level.block.BushBlock
                    || state.is(BlockTags.FLOWERS));
        }

        @Override
        public boolean empty(int x, int y, int z) {
            var chunk = surveyed.get(ChunkPos.asLong(x >> 4, z >> 4));
            return chunk != null && y >= chunk.getMinBuildHeight() && y < chunk.getMaxBuildHeight()
                    && chunk.getBlockState(new BlockPos(x, y, z)).isAir();
        }

        void recordOverlap(String label) {
            var overlap = new SkyforgeWaterOverlap();
            groundByChunk.forEach((key, ground) -> overlap.sample(surveyed.get(key), ground.comparison));
            SkyforgeAutomatedAcceptanceHarness.record(overlap.report(label + "Hydro"));
            if (SkyforgeClusterLandscape.transfers(owner)) {
                var fidelity = new SkyforgeClusterLandscape(owner.groupOrdinal());
                groundByChunk.forEach((key, ground) -> fidelity.sample(surveyed.get(key), ground.comparison));
                SkyforgeAutomatedAcceptanceHarness.record(fidelity.evidence(label));
                if (SkyforgeClusterSummits.enabled())
                    SkyforgeAutomatedAcceptanceHarness.record(fidelity.summitEvidence(label, owner.groupOrdinal(), groundByChunk));
            }
            if (owner.groupIdentifier().equals("sf-imp-1526-spine")) {
                var drainage = new SkyforgeSpineDrainage();
                groundByChunk.forEach((key, ground) ->
                        drainage.sample(surveyed.get(key).getPos(), ground.comparison, this));
                SkyforgeAutomatedAcceptanceHarness.record(drainage.report());
            }
        }

        void record(String island) {
            SkyforgeAutomatedAcceptanceHarness.record(heights.evidence(island));
            if (!REOPEN_ACCEPTANCE_CASE.equals(SkyforgeAutomatedAcceptanceHarness.caseId())) {
                SkyforgeAutomatedAcceptanceHarness.record(SkyforgeSurfaceComparison.evidence("member" + owner.groupOrdinal(), groundByChunk));
                recordOverlap("member" + owner.groupOrdinal());
                SkyforgeAutomatedAcceptanceHarness.record(SkyforgeRuntimePerformanceMetrics.measure(
                        "cluster.waterSurvey", () -> water.evidence(island, this)));
                SkyforgeAutomatedAcceptanceHarness.record(Map.of(
                        island + "LogColumnsAtSurface", logColumnsAtSurface,
                        island + "LogColumnsBelowSurface", logColumnsBelowSurface,
                        island + "LogColumnsAboveSurface", logColumnsAboveSurface));
            }
        }
    }

    private static boolean remoteClientJoinPassed() {
        if (!Boolean.getBoolean(WAIT_FOR_CLIENT_PROPERTY)) {
            return true;
        }
        String configured = System.getProperty(CLIENT_RESULT_FILE_PROPERTY);
        if (configured == null || configured.isBlank()) {
            throw new IllegalStateException(
                    "remote-client acceptance requires system property " + CLIENT_RESULT_FILE_PROPERTY);
        }
        Path result = Path.of(configured).toAbsolutePath().normalize();
        if (!Files.isRegularFile(result)) {
            return false;
        }
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(result)) {
            properties.load(input);
        } catch (IOException exception) {
            throw new IllegalStateException("failed to read remote-client acceptance result " + result, exception);
        }
        return "PASS".equals(properties.getProperty("status"))
                && "true".equals(properties.getProperty("remoteServerJoin"))
                && "true".equals(properties.getProperty("spawnSupported"))
                && "false".equals(properties.getProperty("singleplayerServer"));
    }

    private static void installServerAcceptanceWarmupChunks() {
        List<SkyIslandWorldVolume> volumes = catalog().volumes();
        addBoundsChunkKeys(volumes.get(0).bounds(), forestProofChunkKeys);
        addBoundsChunkKeys(volumes.get(1).bounds(), providerProofChunkKeys);
        Set<Long> islandChunkKeys = allProofChunkKeys();
        Set<Long> chunkKeys = new LinkedHashSet<>(islandChunkKeys);
        addWarmupMargin(chunkKeys, islandChunkKeys, 2);
        chunkKeys.add(exteriorWitnessChunk().toLong());
        SkyforgeAutomatedAcceptanceHarness.installWarmupChunkKeys(chunkKeys);
    }

    private static List<Long> proofChunkKeysForReopen() {
        return List.copyOf(allProofChunkKeys());
    }

    private static Set<Long> allProofChunkKeys() {
        Set<Long> keys = new LinkedHashSet<>(forestProofChunkKeys);
        keys.addAll(providerProofChunkKeys);
        return keys;
    }

    private static void addBoundsChunkKeys(WorldBounds bounds, Set<Long> target) {
        int minimumChunkX = Math.floorDiv((int) Math.ceil(bounds.minimumX()), 16);
        int maximumChunkX = Math.floorDiv((int) Math.floor(bounds.maximumX()), 16);
        int minimumChunkZ = Math.floorDiv((int) Math.ceil(bounds.minimumZ()), 16);
        int maximumChunkZ = Math.floorDiv((int) Math.floor(bounds.maximumZ()), 16);
        for (int chunkX = minimumChunkX; chunkX <= maximumChunkX; chunkX++) {
            for (int chunkZ = minimumChunkZ; chunkZ <= maximumChunkZ; chunkZ++) {
                target.add(new ChunkPos(chunkX, chunkZ).toLong());
            }
        }
    }

    private static void addWarmupMargin(Set<Long> target, Set<Long> footprint, int radius) {
        for (long key : footprint) {
            int chunkX = ChunkPos.getX(key);
            int chunkZ = ChunkPos.getZ(key);
            for (int x = chunkX - radius; x <= chunkX + radius; x++) {
                for (int z = chunkZ - radius; z <= chunkZ + radius; z++) {
                    target.add(new ChunkPos(x, z).toLong());
                }
            }
        }
    }

    private static boolean advanceProviderBiomeCandidates(ServerLevel level) {
        List<SkyIslandWorldVolume> volumes = catalog().volumes();
        if (volumes.size() != 2) {
            throw new IllegalStateException("SF-IMP-0054 provider preflight requires exactly two island volumes");
        }
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        var providerBiomeSource = generator.getBiomeSource();
        var providerBiomeSampler = level.getChunkSource().randomState().sampler();
        if (!providerBiomePreflightInitialized) {
            providerBiomeSourceClass = providerBiomeSource.getClass().getName();
            providerBiomeSourcePossibleBiomes = providerBiomeSource.possibleBiomes().stream()
                    .map(holder -> holder.unwrapKey()
                            .map(key -> key.location().toString())
                            .orElse("unregistered"))
                    .sorted()
                    .toList();
            List<ProviderBiomePreflightPoint> points = new ArrayList<>();
            var members = alphaClusterReview() ? SkyforgeNeoForge1211DevRuntime.catalog().volumes() : volumes;
            var biomes = SkyforgeClusterSummits.hub() ? List.of(Biomes.BIRCH_FOREST, Biomes.MEADOW, Biomes.TAIGA)
                    : SkyforgeClusterSummits.enabled() ? List.of(Biomes.TAIGA, Biomes.TAIGA, Biomes.TAIGA)
                    : List.of(Biomes.PLAINS, Biomes.TAIGA, Biomes.BIRCH_FOREST);
            for (int i = 2; i < members.size(); i++)
                satellites.add(new Satellite(members.get(i), biomes.get(SkyforgeClusterSummits.profileOrdinal(i) - 2)));
            for (SkyIslandWorldVolume volume : members) {
                WorldBounds bounds = volume.bounds();
                int minimumX = (int) Math.ceil(bounds.minimumX());
                int maximumX = (int) Math.floor(bounds.maximumX());
                int minimumZ = (int) Math.ceil(bounds.minimumZ());
                int maximumZ = (int) Math.floor(bounds.maximumZ());
                int firstX = Math.floorDiv(minimumX, PROVIDER_PREFLIGHT_QUART_STEP)
                        * PROVIDER_PREFLIGHT_QUART_STEP;
                int firstZ = Math.floorDiv(minimumZ, PROVIDER_PREFLIGHT_QUART_STEP)
                        * PROVIDER_PREFLIGHT_QUART_STEP;
                boolean providerIsland = volume.id().equals(volumes.get(1).id());
                for (int worldX = firstX; worldX <= maximumX; worldX += PROVIDER_PREFLIGHT_QUART_STEP) {
                    for (int worldZ = firstZ; worldZ <= maximumZ; worldZ += PROVIDER_PREFLIGHT_QUART_STEP) {
                        if (bounds.contains(worldX, bounds.maximumY(), worldZ)) {
                            points.add(new ProviderBiomePreflightPoint(volume, worldX, worldZ, providerIsland));
                        }
                    }
                }
            }
            providerBiomePreflightPoints = List.copyOf(points);
            providerBiomePreflightInitialized = true;
            LOGGER.log(System.Logger.Level.INFO,
                    "SF-IMP-1526 biome preflight started: surfaceProbes=" + providerBiomePreflightPoints.size()
                            + ", batchLimit=" + PROVIDER_PREFLIGHT_SAMPLES_PER_TICK);
        }

        int processed = 0;
        while (providerBiomePreflightCursor < providerBiomePreflightPoints.size()
                && processed < PROVIDER_PREFLIGHT_SAMPLES_PER_TICK) {
            ProviderBiomePreflightPoint point = providerBiomePreflightPoints.get(providerBiomePreflightCursor++);
            processed++;
            var surface = SkyforgeNeoForge1211SurfaceStage.queryBaseHeightClaim(
                    point.volume().id(),
                    point.worldX(),
                    point.worldZ(),
                    Heightmap.Types.WORLD_SURFACE_WG,
                    level.getMinBuildHeight(),
                    level.getHeight());
            if (surface.isEmpty()) {
                continue;
            }
            int surfaceY = surface.orElseThrow().height();
            long chunkKey = new ChunkPos(point.worldX() >> 4, point.worldZ() >> 4).toLong();
            if (alphaClusterReview() && point.volume().id().groupOrdinal() >= 2) {
                satellites.get(point.volume().id().groupOrdinal() - 2).keys.add(chunkKey);
                continue;
            }
            if (point.providerIsland()) {
                providerProofChunkKeys.add(chunkKey);
                islandBiomeFieldChunkKeys.add(chunkKey);
                providerBiomePreflightSurfaceSamples = Math.addExact(
                        providerBiomePreflightSurfaceSamples, 1);
                ResourceKey<Biome> sourceBiome = providerBiomeSource.getNoiseBiome(
                                QuartPos.fromBlock(point.worldX()),
                                QuartPos.fromBlock(surfaceY),
                                QuartPos.fromBlock(point.worldZ()),
                                providerBiomeSampler)
                        .unwrapKey()
                        .orElseThrow(() -> new IllegalStateException(
                                "active provider biome source returned an unregistered biome at preflight surface sample"));
                providerBiomePreflightDistribution.merge(sourceBiome.location().toString(), 1, Math::addExact);
                if (UPPER_BIOME.equals(sourceBiome)) {
                    providerBiomePreflightTargetSamples = Math.addExact(providerBiomePreflightTargetSamples, 1);
                }
            } else {
                forestProofChunkKeys.add(chunkKey);
            }
        }

        int scanPercent = providerBiomePreflightPoints.isEmpty()
                ? 100
                : providerBiomePreflightCursor * 100 / providerBiomePreflightPoints.size();
        if (scanPercent != providerBiomePreflightLastReportedPercent
                && (scanPercent == 100 || scanPercent / 10 > providerBiomePreflightLastReportedPercent / 10)) {
            providerBiomePreflightLastReportedPercent = scanPercent;
            LOGGER.log(System.Logger.Level.INFO,
                    "SF-IMP-1526 biome preflight surface scan: " + scanPercent + "% ("
                            + providerBiomePreflightCursor + "/" + providerBiomePreflightPoints.size()
                            + " probes; forestChunks=" + forestProofChunkKeys.size()
                            + ", providerChunks=" + providerProofChunkKeys.size() + ")");
        }
        if (providerBiomePreflightCursor < providerBiomePreflightPoints.size()) {
            return false;
        }

        if (!providerSpawnCandidateScanStarted) {
            providerSpawnCandidateChunkKeys = List.copyOf(providerProofChunkKeys);
            providerSpawnCandidateScanStarted = true;
        }
        int spawnCandidatesProcessed = 0;
        SkyIslandWorldVolume providerVolume = volumes.get(1);
        while (providerSpawnCandidateCursor < providerSpawnCandidateChunkKeys.size()
                && spawnCandidatesProcessed < PROVIDER_PREFLIGHT_SAMPLES_PER_TICK) {
            long chunkKey = providerSpawnCandidateChunkKeys.get(providerSpawnCandidateCursor++);
            spawnCandidatesProcessed++;
            ChunkPos chunkPos = new ChunkPos(chunkKey);
            int worldX = chunkPos.getMiddleBlockX();
            int worldZ = chunkPos.getMiddleBlockZ();
            var centerSurface = SkyforgeNeoForge1211SurfaceStage.queryBaseHeightClaim(
                    providerVolume.id(),
                    worldX,
                    worldZ,
                    Heightmap.Types.WORLD_SURFACE_WG,
                    level.getMinBuildHeight(),
                    level.getHeight());
            centerSurface.ifPresent(claim -> providerSpawnCandidates.put(
                    chunkKey, new BlockPos(worldX, claim.height(), worldZ)));
        }
        if (providerSpawnCandidateCursor < providerSpawnCandidateChunkKeys.size()) {
            int percent = providerSpawnCandidateChunkKeys.isEmpty()
                    ? 100 : providerSpawnCandidateCursor * 100 / providerSpawnCandidateChunkKeys.size();
            LOGGER.log(System.Logger.Level.INFO,
                    "SF-IMP-1526 biome preflight spawn scan: " + percent + "% ("
                            + providerSpawnCandidateCursor + "/" + providerSpawnCandidateChunkKeys.size()
                            + " provider surface chunks)");
            return false;
        }
        providerReviewSpawn = providerSpawnCandidates.values().stream()
                .min(Comparator.comparingLong(
                        SkyforgeNeoForge1211BiomePopulationDevRuntime::distanceFromProviderIslandCenter))
                .orElse(null);
        if (forestProofChunkKeys.isEmpty() || providerProofChunkKeys.isEmpty()) {
            throw new IllegalStateException("SF-IMP-0054 full-surface preflight found an island without surface chunks: forest="
                    + forestProofChunkKeys.size() + ", provider=" + providerProofChunkKeys.size());
        }
        if (SkyforgeRuntimePerformanceMetrics.enabled()) {
            LOGGER.log(System.Logger.Level.INFO,
                    "SF-IMP-1526 generation performance evidence: "
                            + SkyforgeRuntimePerformanceMetrics.evidence());
        }
        return true;
    }

    private static Comparator<Long> chunkKeyOrder() {
        return Comparator.comparingInt((Long key) -> ChunkPos.getX(key))
                .thenComparingInt(key -> ChunkPos.getZ(key));
    }

    private static long distanceFromProviderIslandCenter(BlockPos sample) {
        var providerBounds = catalog().volumes().get(1).bounds();
        long providerCenterX = alphaClusterReview()
                ? Math.round((providerBounds.minimumX() + providerBounds.maximumX()) * 0.5)
                : Boolean.getBoolean(TECTONIC_COMBINED_REVIEW_PROPERTY) ? 384L : 176L;
        long dx = sample.getX() - providerCenterX;
        long providerCenterZ = alphaClusterReview()
                ? Math.round((providerBounds.minimumZ() + providerBounds.maximumZ()) * 0.5)
                : 0L;
        long dz = sample.getZ() - providerCenterZ;
        return dx * dx + dz * dz;
    }

    /**
     * The server may generate its original spawn chunks before the provider preflight installs the
     * exact island chunk sets. Once the bounded warmup is complete, reconcile every proof chunk
     * against the native population coordinator. Already processed chunks are idempotent; this
     * catches spawn chunks whose generation callback ran before preflight could admit them.
     */
    private static void reconcileWarmupProofFootprint(ServerLevel level) {
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        for (long chunkKey : allProofChunkKeys()) {
            ChunkPos chunkPos = new ChunkPos(chunkKey);
            ChunkAccess chunk = level.getChunkSource().getChunkNow(chunkPos.x, chunkPos.z);
            if (chunk == null) {
                throw new IllegalStateException(
                        "SF-IMP-0054 warmed proof chunk is not present in the server cache: " + chunkPos);
            }
            populate(level, chunk, generator);
        }
    }

    private static int countExteriorWitnessNonAirBlocks(ServerLevel level) {
        ChunkAccess chunk = level.getChunkSource().getChunkNow(
                exteriorWitnessChunk().x,
                exteriorWitnessChunk().z);
        if (chunk == null) {
            throw new IllegalStateException("void exterior witness chunk was not loaded by acceptance warmup");
        }
        int nonAirBlocks = 0;
        BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
        int minimumY = level.getMinBuildHeight();
        int maximumY = minimumY + level.getHeight();
        for (int x = exteriorWitnessChunk().getMinBlockX(); x <= exteriorWitnessChunk().getMaxBlockX(); x++) {
            for (int z = exteriorWitnessChunk().getMinBlockZ(); z <= exteriorWitnessChunk().getMaxBlockZ(); z++) {
                for (int y = minimumY; y < maximumY; y++) {
                    position.set(x, y, z);
                    if (!chunk.getBlockState(position).isAir()) {
                        nonAirBlocks++;
                    }
                }
            }
        }
        return nonAirBlocks;
    }

    private SkyforgeNeoForge1211BiomePopulationDevRuntime() {}

    static boolean enabled() {
        return Boolean.getBoolean(ENABLE_PROPERTY);
    }

    static synchronized void installFromSystemProperty() {
        if (!enabled() || persistentBinding != null) {
            return;
        }
        if (Boolean.getBoolean(TECTONIC_COMBINED_REVIEW_PROPERTY) || alphaClusterReview()) {
            if (!SkyforgeNeoForge1211SurfaceStage.hasActiveBinding()
                    || !SkyforgeNeoForge1211SurfaceStage.hasNativeSurfaceAdaptation()) {
                throw new IllegalStateException(
                        "SF-IMP-0054 combined Tectonic/ecology review requires the accepted native surface binding");
            }
        } else {
            if (SkyforgeNeoForge1211SurfaceStage.hasActiveBinding()) {
                throw new IllegalStateException("cannot install SF-IMP-0054 biome proof over another Skyforge binding");
            }
            persistentBinding = SkyforgeNeoForge1211SurfaceStage.install(
                    adapter(),
                    new SkyforgeNeoForge1211ChunkWriter(new MinecraftBlockStateResolver()));
        }
        if (!Boolean.getBoolean(PROVIDER_BIOME_PROPERTY)) {
            List<SkyIslandWorldVolume> volumes = catalog().volumes();
            addBoundsChunkKeys(volumes.get(0).bounds(), forestProofChunkKeys);
            addBoundsChunkKeys(volumes.get(1).bounds(), providerProofChunkKeys);
        }
        if (SkyforgeAutomatedAcceptanceHarness.serverMode()
                && !Boolean.getBoolean(PROVIDER_BIOME_PROPERTY)) {
            installServerAcceptanceWarmupChunks();
        }
        String specimenLayout = alphaClusterReview()
                ? "review the planner-authored Massif/Basin cluster at varied heights; "
                : Boolean.getBoolean(TECTONIC_COMBINED_REVIEW_PROPERTY)
                ? "review the Tectonic Massif at x=0 and the same-level Basin at x=384; "
                        + "the exterior witness is chunk (11, 0). "
                : "review the legacy tableland pair at x=0 and x=176; ";
        LOGGER.log(
                System.Logger.Level.INFO,
                "Skyforge SF-IMP-0054 side-by-side surface-ecology specimen enabled. Create a NEW disposable "
                        + "Skyforge Development world and " + specimenLayout
                        + "both islands run their complete admitted VEGETAL_DECORATION surface-ecology route "
                        + "within exact volume ownership.");
    }

    static synchronized void populate(
            WorldGenLevel level,
            ChunkAccess chunk,
            ChunkGenerator generator) {
        if (!enabled() || proofComplete) {
            return;
        }
        // Never let a canopy occupy the future provider surface of a neighboring
        // ProtoChunk. The post-tick pass above owns cluster decoration.
        if (alphaClusterReview() && !(level instanceof ServerLevel)) return;
        boolean providerMode = Boolean.getBoolean(PROVIDER_BIOME_PROPERTY);
        // A partial discovery set can otherwise satisfy evaluateCompletion prematurely.
        if (providerMode && (!providerWarmupPrepared
                || REOPEN_ACCEPTANCE_CASE.equals(SkyforgeAutomatedAcceptanceHarness.caseId()))) {
            return;
        }
        ChunkPos chunkPos = chunk.getPos();
        long chunkKey = chunkPos.toLong();
        boolean forestIsland = forestProofChunkKeys.contains(chunkKey);
        boolean providerIsland = providerProofChunkKeys.contains(chunkKey);
        boolean selectedProofChunk = forestIsland || providerIsland;
        if (!selectedProofChunk || !scannedProofChunks.add(chunkPos.toLong())) {
            return;
        }
        if (!SkyforgeNeoForge1211SurfaceStage.hasActiveBinding()) {
            throw new IllegalStateException("SF-IMP-0054 biome proof ran without its Skyforge binding");
        }

        var volumes = catalog().volumes();
        if (volumes.size() != 2) {
            throw new IllegalStateException("SF-IMP-0054 fixture requires exactly two side-by-side volumes");
        }
        if (forestIsland == providerIsland) {
            throw new IllegalStateException("SF-IMP-0054 side-by-side proof chunk has ambiguous ownership: " + chunkPos);
        }
        SkyIslandWorldVolumeId volumeId = forestIsland ? volumes.get(0).id() : volumes.get(1).id();

        if (providerMode && "not-sampled".equals(providerBiomeSourceClass)) {
            var biomeSource = generator.getBiomeSource();
            providerBiomeSourceClass = biomeSource.getClass().getName();
            providerBiomeSourcePossibleBiomes = biomeSource.possibleBiomes().stream()
                    .map(holder -> holder.unwrapKey()
                            .map(key -> key.location().toString())
                            .orElse("unregistered"))
                    .sorted()
                    .toList();
        }
        SkyforgeExactVolumeBiomeResolver resolver = providerMode
                ? islandBiomeFieldResolver(volumes.get(0).id(), volumes.get(1).id())
                : (candidateVolumeId, x, y, z) -> {
            if (candidateVolumeId.equals(volumes.get(0).id())) {
                return Biomes.FOREST;
            }
            if (candidateVolumeId.equals(volumes.get(1).id())) {
                return UPPER_BIOME;
            }
            throw new IllegalArgumentException(
                    "unknown SF-IMP-0054 proof volume: " + candidateVolumeId.path());
        };
        var surface = SkyforgeNativeSurfacePopulationCoordinator.findSurface(level, volumeId, chunkPos);
        if (surface.isEmpty()) {
            evaluateCompletion(volumes.get(0).id(), volumes.get(1).id());
            return;
        }
        var sample = surface.orElseThrow();
        var plan = SkyforgeNativeSurfacePopulationPlan.surfaceEcology(
                volumeId, resolver, MAXIMUM_ATTACHMENT_DEPTH);
        if (level instanceof ServerLevel server) SkyforgeClusterOres.populate(server, plan, chunkPos);
        var population = surfaceEcologyCoordinator.populate(level, generator, plan, chunkPos);
        if (!population.terrainPresent() || population.phases().isEmpty()) {
            throw new IllegalStateException("SF-IMP-0054 surface-ecology coordinator did not process "
                    + volumeId.path() + " at " + chunkPos);
        }
        SkyforgeNativeBiomePopulationRunner.Result nativeResult = population.phases().get(0).nativeResult();
        ResourceKey<Biome> expectedBiome = forestIsland ? Biomes.FOREST : UPPER_BIOME;
        requireChunkResult(forestIsland ? "Forest island" : "provider island", nativeResult, expectedBiome);
        if (providerMode && islandBiomeFieldChunkKeys.contains(chunkKey)
                && UPPER_BIOME.equals(nativeResult.biomeKey())) {
            upperIslandBiomeFieldSampleKey = nativeResult.biomeKey();
            islandBiomeFieldCandidateProofChunks.add(chunkKey);
        }
        if (alphaClusterReview() && providerMode) {
            reviewBiomeChunksPending.add(chunkKey);
        }
        if (providerMode) {
            recordProviderBiomeEvidence(
                    level, generator, sample.x(), sample.firstFreeY(), sample.z(), nativeResult.biomeKey());
        }
        VegetationEvidence vegetation = scanVegetation(level, chunk, sample.firstFreeY());
        if (forestIsland) {
            lowerAggregate.add(nativeResult, vegetation);
        } else {
            upperAggregate.add(nativeResult, vegetation);
        }
        eligibleProofChunks.add(chunkKey);
        evaluateCompletion(volumes.get(0).id(), volumes.get(1).id());
    }

    private static void recordProviderBiomeEvidence(
            WorldGenLevel level,
            ChunkGenerator generator,
            int x,
            int y,
            int z,
            ResourceKey<Biome> liveBiome) {
        islandBiomeFieldColumnDistribution.merge(liveBiome.location().toString(), 1, Math::addExact);
        ResourceKey<Biome> sourceBiome = generator.getBiomeSource().getNoiseBiome(
                        QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z),
                        serverLevel(level).getChunkSource().randomState().sampler())
                .unwrapKey()
                .orElseThrow(() -> new IllegalStateException("active provider source returned an unregistered biome"));
        providerBiomeSourceColumnDistribution.merge(sourceBiome.location().toString(), 1, Math::addExact);
        if (!liveBiome.equals(sourceBiome)) {
            providerBiomeSourceFieldMismatches = Math.addExact(providerBiomeSourceFieldMismatches, 1);
        }
    }

    private static void evaluateCompletion(
            SkyIslandWorldVolumeId lowerId,
            SkyIslandWorldVolumeId upperId) {
        int expectedCandidateChunks = forestProofChunkKeys.size() + providerProofChunkKeys.size();
        if (scannedProofChunks.size() < expectedCandidateChunks) {
            return;
        }
        if (lowerAggregate.chunks != forestProofChunkKeys.size()
                || upperAggregate.chunks != providerProofChunkKeys.size()) {
            throw new IllegalStateException("SF-IMP-0054 did not populate every preflighted island surface chunk: "
                    + "forest=" + lowerAggregate.chunks + "/" + forestProofChunkKeys.size()
                    + ", provider=" + upperAggregate.chunks + "/" + providerProofChunkKeys.size()
                    + ", scanned=" + scannedProofChunks.size() + "/" + expectedCandidateChunks);
        }
        requireAggregate("lower", lowerAggregate, Biomes.FOREST);
        requireAggregate("upper", upperAggregate,
                Boolean.getBoolean(PROVIDER_BIOME_PROPERTY) ? UPPER_BIOME : null);
        if (Boolean.getBoolean(PROVIDER_BIOME_PROPERTY)
                && !islandBiomeFieldCandidateProofChunks.containsAll(islandBiomeFieldChunkKeys)) {
            throw new IllegalStateException("SF-IMP-0054 island biome field did not survive native population: "
                    + "targetChunks=" + islandBiomeFieldChunkKeys.size()
                    + ", matchingPopulationChunks=" + islandBiomeFieldCandidateProofChunks.size());
        }
        completeProof(lowerId, upperId);
    }

    private static SkyforgeExactVolumeBiomeResolver islandBiomeFieldResolver(
            SkyIslandWorldVolumeId lowerId,
            SkyIslandWorldVolumeId upperId) {
        return (volumeId, x, y, z) -> {
            if (volumeId.equals(lowerId)) {
                return Biomes.FOREST;
            }
            if (volumeId.equals(upperId)) {
                return UPPER_BIOME;
            }
            throw new IllegalArgumentException("unknown SF-IMP-0054 proof volume: " + volumeId.path());
        };
    }

    private static void completeProof(
            SkyIslandWorldVolumeId lowerId,
            SkyIslandWorldVolumeId upperId) {
        if (proofComplete) {
            return;
        }
        requireAggregate("lower", lowerAggregate, Biomes.FOREST);
        requireAggregate("upper", upperAggregate,
                Boolean.getBoolean(PROVIDER_BIOME_PROPERTY) ? UPPER_BIOME : null);
        proofComplete = true;
        LOGGER.log(
                System.Logger.Level.INFO,
                "SF-IMP-0054 SIDE-BY-SIDE SURFACE ECOLOGY PASS: scannedChunks=" + scannedProofChunks.size()
                        + ", eligibleChunks=" + eligibleProofChunks.size()
                        + ", lower={volume=" + lowerId.path()
                        + ", biomeDistribution=" + lowerAggregate.biomeCounts
                        + ", attempted=" + lowerAggregate.attemptedFeatures
                        + ", successful=" + lowerAggregate.successfulFeatures
                        + ", attachments=" + lowerAggregate.attachmentWrites
                        + ", logs=" + lowerAggregate.logBlocks
                        + ", leaves=" + lowerAggregate.leafBlocks
                        + ", surfaceChunks=" + lowerAggregate.chunks
                        + "}, upper={volume=" + upperId.path()
                        + ", biomeDistribution=" + upperAggregate.biomeCounts
                        + ", attempted=" + upperAggregate.attemptedFeatures
                        + ", successful=" + upperAggregate.successfulFeatures
                        + ", attachments=" + upperAggregate.attachmentWrites
                        + ", logs=" + upperAggregate.logBlocks
                        + ", leaves=" + upperAggregate.leafBlocks
                        + ", surfaceChunks=" + upperAggregate.chunks
                        + "}. Every preflighted surface chunk ran the admitted native surface-ecology route; "
                        + "both islands produced persistent native tree vegetation under separate exact-volume ownership.");
    }

    @SuppressWarnings("deprecation")
    private static ServerLevel serverLevel(WorldGenLevel level) {
        if (level instanceof ServerLevel serverLevel) {
            return serverLevel;
        }
        if (level instanceof WorldGenRegion region) {
            return region.getLevel();
        }
        throw new IllegalStateException("provider biome diagnostics require ServerLevel or WorldGenRegion");
    }

    private static VegetationEvidence scanVegetation(
            WorldGenLevel level,
            ChunkAccess chunk,
            int surfaceY) {
        if (alphaClusterReview()) {
            return SkyforgeRuntimePerformanceMetrics.measure(
                    "cluster.scanVegetation", () -> scanClusterVegetation(chunk));
        }
        ChunkPos chunkPos = chunk.getPos();
        int logs = 0;
        int leaves = 0;
        int minimumY = Math.max(level.getMinBuildHeight(), surfaceY);
        int maximumY = Math.min(
                level.getMinBuildHeight() + level.getHeight() - 1,
                surfaceY + VEGETATION_SCAN_HEIGHT);
        for (int x = chunkPos.getMinBlockX(); x <= chunkPos.getMaxBlockX(); x++) {
            for (int z = chunkPos.getMinBlockZ(); z <= chunkPos.getMaxBlockZ(); z++) {
                for (int y = minimumY; y <= maximumY; y++) {
                    var state = level.getBlockState(new BlockPos(x, y, z));
                    if (state.is(BlockTags.LOGS)) {
                        logs++;
                    }
                    if (state.is(BlockTags.LEAVES)) {
                        leaves++;
                    }
                }
            }
        }
        return new VegetationEvidence(logs, leaves);
    }

    // The two cluster footprints are horizontally disjoint. A single authored height
    // per chunk can miss entire trees after relief projection, even on reopen.
    private static VegetationEvidence scanClusterVegetation(ChunkAccess chunk) {
        int logs = 0;
        int leaves = 0;
        for (var section : chunk.getSections()) {
            if (section.hasOnlyAir() || !section.maybeHas(
                    state -> state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES))) {
                continue;
            }
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        var state = section.getBlockState(x, y, z);
                        if (state.is(BlockTags.LOGS)) logs++;
                        if (state.is(BlockTags.LEAVES)) leaves++;
                    }
                }
            }
        }
        return new VegetationEvidence(logs, leaves);
    }

    private static void requireChunkResult(
            String label,
            SkyforgeNativeBiomePopulationRunner.Result result,
            ResourceKey<Biome> expectedBiome) {
        if (!result.biomeKey().equals(expectedBiome)) {
            throw new IllegalStateException(label + " proof volume resolved unexpected biome: "
                    + result.biomeKey().location());
        }
        if (result.attemptedFeatures() == 0) {
            throw new IllegalStateException(label + " proof biome exposed no vegetal decoration features");
        }
    }

    private static void requireAggregate(
            String label,
            Aggregate aggregate,
            ResourceKey<Biome> expectedBiome) {
        if (expectedBiome != null && !aggregate.biomeCounts.containsKey(expectedBiome.location())) {
            throw new IllegalStateException(label + " proof aggregate resolved unexpected biome: "
                    + aggregate.biomeCounts + ", required=" + expectedBiome.location());
        }
        if (aggregate.successfulFeatures == 0) {
            throw new IllegalStateException(label + " proof biome produced no successful native vegetation placements "
                    + "across " + aggregate.chunks + " eligible deterministic chunks; attempted="
                    + aggregate.attemptedFeatures + ", features=" + aggregate.featureKeys);
        }
        if (!aggregate.hasTreeEvidence()) {
            throw new IllegalStateException(label + " proof biome reported native feature success but produced no "
                    + "persistent visible tree evidence across " + aggregate.chunks
                    + " eligible chunks; logs=" + aggregate.logBlocks
                    + ", leaves=" + aggregate.leafBlocks
                    + ", attachments=" + aggregate.attachmentWrites
                    + ", successfulFeatures=" + aggregate.successfulFeatures
                    + ", features=" + aggregate.featureKeys);
        }
    }

    static ResourceKey<Biome> configuredBiomeKey(String identifier) {
        Objects.requireNonNull(identifier, "identifier");
        String value = identifier.trim();
        if (value.isEmpty()) {
            throw new IllegalArgumentException("configured biome key must not be blank");
        }
        try {
            return ResourceKey.create(Registries.BIOME, ResourceLocation.parse(value));
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("invalid configured biome key: " + identifier, exception);
        }
    }

    static SkyIslandWorldCatalog catalog() {
        if (alphaClusterReview()) {
            return PairControls.CATALOG;
        }
        if (Boolean.getBoolean(TECTONIC_COMBINED_REVIEW_PROPERTY)) {
            SkyIslandWorldCatalog terrainCatalog = SkyforgeNeoForge1211DevRuntime.catalog();
            if (terrainCatalog.volumes().size() != 2) {
                throw new IllegalStateException(
                        "combined SF-IMP-0054 review requires the same-level Massif/Basin terrain catalog");
            }
            return terrainCatalog;
        }
        long lowerSeed = ROOT_SEED ^ 0x464f52455354L;
        long upperSeed = ROOT_SEED ^ 0x5441494741L;
        var lowerId = new SkyIslandWorldVolumeId(ROOT_SEED, "sf-imp-0054-biomes", 0, 0, lowerSeed);
        var upperId = new SkyIslandWorldVolumeId(ROOT_SEED, "sf-imp-0054-biomes", 0, 1, upperSeed);
        var lower = new SkyIslandWorldVolume(
                lowerId,
                new WorldBounds(-72.0, 72.0, 96.0, 168.0, -72.0, 72.0),
                compileTableland(lowerSeed, 0.0, 136.0));
        var upper = new SkyIslandWorldVolume(
                upperId,
                new WorldBounds(104.0, 248.0, 96.0, 168.0, -72.0, 72.0),
                compileTableland(upperSeed, 176.0, 136.0));
        return new SkyIslandWorldCatalog(ROOT_SEED, List.of(lower, upper));
    }

    private static boolean alphaClusterReview() {
        return Boolean.getBoolean(ALPHA_CLUSTER_REVIEW_PROPERTY);
    }

    // Preserve the original paired acceptance and its fixed sampling order.
    private static final class PairControls {
        private static final SkyIslandWorldCatalog ALL = SkyforgeNeoForge1211DevRuntime.catalog();
        static final SkyIslandWorldCatalog CATALOG = new SkyIslandWorldCatalog(ALL.rootSeed(), ALL.volumes().subList(0, 2));
    }

    private static SkyforgeNeoForge1211ChunkAdapter adapter() {
        return new SkyforgeNeoForge1211ChunkAdapter(
                catalog(),
                SkyIslandTerrainProfile.reference(),
                new SkyforgeMinecraftBlockPalette());
    }

    private static CompiledSkyIslandVolume compileTableland(long seed, double centerX, double elevation) {
        var descriptor = new SkyIslandVolumeDescriptor(
                SkyIslandVolumeDescriptor.SCHEMA_VERSION_1,
                seed,
                centerX,
                0.0,
                elevation,
                56.0,
                12.0,
                28.0,
                10.0,
                0.0,
                0.15,
                0.70,
                0.0,
                0.0,
                18.0);
        var provider = SkyIslandMorphologyProviders.builtInId(MorphologyFamily.TABLELAND);
        return new EnrichedProviderMorphologySkyIslandVolumeRecipe().compile(
                descriptor,
                new ProviderMorphologyEnrichment(provider, 0.0, 0.0),
                SkyIslandMorphologyProviders.builtInRegistry());
    }

    private record VegetationEvidence(int logBlocks, int leafBlocks) {
        VegetationEvidence {
            if (logBlocks < 0 || leafBlocks < 0) {
                throw new IllegalArgumentException("vegetation evidence counts must be non-negative");
            }
        }
    }

    private record ProviderBiomePreflightPoint(
            SkyIslandWorldVolume volume,
            int worldX,
            int worldZ,
            boolean providerIsland) {
        private ProviderBiomePreflightPoint {
            Objects.requireNonNull(volume, "volume");
        }
    }

    private record ReviewPresentationKey(SkyIslandWorldVolumeId volumeId, long chunkKey) {
        private ReviewPresentationKey {
            Objects.requireNonNull(volumeId, "volumeId");
        }
    }

    private static final class Aggregate {
        private int chunks;
        private int attemptedFeatures;
        private int successfulFeatures;
        private int attachmentWrites;
        private int logBlocks;
        private int leafBlocks;
        private final Map<ResourceLocation, Integer> biomeCounts = new TreeMap<>(Comparator.comparing(ResourceLocation::toString));
        private final Set<ResourceLocation> featureKeys = new LinkedHashSet<>();

        void add(
                SkyforgeNativeBiomePopulationRunner.Result result,
                VegetationEvidence vegetation) {
            chunks = Math.addExact(chunks, 1);
            biomeCounts.merge(result.biomeKey().location(), 1, Math::addExact);
            attemptedFeatures = Math.addExact(attemptedFeatures, result.attemptedFeatures());
            successfulFeatures = Math.addExact(successfulFeatures, result.successfulFeatures());
            attachmentWrites = Math.addExact(attachmentWrites, result.attachmentWrites());
            logBlocks = Math.addExact(logBlocks, vegetation.logBlocks());
            leafBlocks = Math.addExact(leafBlocks, vegetation.leafBlocks());
            featureKeys.addAll(result.featureKeys());
        }

        boolean hasTreeEvidence() {
            return logBlocks > 0 && leafBlocks > 0;
        }

    }
}
