package io.github.nidaba.skyforge.neoforge1211;

import io.github.nidaba.skyforge.world.SkyIslandWorldVolume;
import io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

/**
 * Immutable native terrain-top representation and bounded near-surface strata captured after
 * surface construction and before biome decoration.
 *
 * <p>This snapshot is deliberately not a worldgen height authority. It exists only so a later
 * Skyforge realization can inherit Minecraft's already-decided surface material profile without
 * mistaking post-surface vegetation or structures for terrain.
 */
final class MinecraftNativeSurfaceSnapshot {
    // Assigned before cache publication, carried with the exact provider snapshot.
    SkyforgeClusterProviderCaveSurvey.Sample caveSample;
    SkyforgeClusterGeology geology;
    int geologyShift;
    private static final int CHUNK_WIDTH = 16;
    private static final int SAMPLE_COUNT = CHUNK_WIDTH * CHUNK_WIDTH;
    static final int SURFACE_STRATA_DEPTH = 8;
    private static final Set<String> VANILLA_MANTLE_FALLBACKS = Set.of(
            "dirt", "coarse_dirt", "rooted_dirt", "mud", "sand", "red_sand");
    private static final int PROFILE_FILTER_RADIUS = 7;
    private static final int PROFILE_SAMPLE_HALO_RADIUS = PROFILE_FILTER_RADIUS;
    private static final int PROFILE_FILTER_WIDTH = CHUNK_WIDTH + PROFILE_SAMPLE_HALO_RADIUS * 2;
    static final int PROVIDER_HEIGHT_HALO_SAMPLE_COUNT = PROFILE_FILTER_WIDTH * PROFILE_FILTER_WIDTH;
    private static final Map<ProviderDatumKey, Integer> PROVIDER_TERRAIN_DATUMS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<ProviderIslandDatumKey, Integer> PROVIDER_ISLAND_TERRAIN_DATUMS =
            new ConcurrentHashMap<>();
    // The 15x15 smoothing kernel needs at most a one-chunk border. Cache immutable provider
    // surface tiles so neighboring halos reuse chunk-level generation instead of thousands of
    // expensive per-column NoiseBasedChunkGenerator.getBaseHeight calls.
    private static final int MAX_CACHED_PROVIDER_SURFACE_CHUNKS = 512;
    private volatile boolean regionalReuse;
    private static final ConcurrentHashMap<ProviderSurfaceChunkKey, MinecraftNativeSurfaceSnapshot>
            PROVIDER_SURFACE_CHUNKS = new ConcurrentHashMap<>();
    private static final AtomicBoolean TRIMMING_PROVIDER_SURFACE_CHUNKS = new AtomicBoolean();
    private static final int MAX_CACHED_PROVIDER_HEIGHT_CHUNKS = 1_024;
    private static final ConcurrentHashMap<ProviderSurfaceChunkKey, int[]>
            PROVIDER_HEIGHT_CHUNKS = new ConcurrentHashMap<>();
    private static final AtomicBoolean TRIMMING_PROVIDER_HEIGHT_CHUNKS = new AtomicBoolean();

    static void auditCaches(String stage) {
        int surfaces = PROVIDER_SURFACE_CHUNKS.size();
        int heights = PROVIDER_HEIGHT_CHUNKS.size();
        var runtime = Runtime.getRuntime();
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(stage + "SurfaceTiles", surfaces,
                stage + "HeightTiles", heights, stage + "HeapBytes", runtime.totalMemory() - runtime.freeMemory(),
                stage + "HeapLimit", runtime.maxMemory()));
        if (surfaces > MAX_CACHED_PROVIDER_SURFACE_CHUNKS || heights > MAX_CACHED_PROVIDER_HEIGHT_CHUNKS)
            throw new IllegalStateException("Provider cache over budget at " + stage);
    }

    private final ChunkPos chunkPos;
    private final int baselineY;
    private final int[] worldYs;
    private final ResourceLocation[] blockKeys;
    private final ResourceLocation[][] surfaceStrata;
    private final int[] providerHeightHalo;
    private final Map<SkyIslandWorldVolumeId, Integer> providerReliefDatums;
    private final int[] waterDepths;
    // Density-stage water and bed samples, before surface rules. Both the
    // detached height-only path and the full provider path use the same scan.
    private int[] formationTile;
    private int seaLevel;

    int seaLevel() { return seaLevel; }
    int summitRise;
    private int[] formationHalo;
    // Server diagnostics only. Use the source chunk before island biome replacement.
    private byte[] waterBiomes;

    byte waterBiome(int i) {
        return waterBiomes == null ? -1 : waterBiomes[i];
    }

    int originalDepth(int i) {
        if (formationHalo == null) return -1;
        int packed = formationHalo[profileHeightIndex(i & 15, i >> 4)];
        return packed == Integer.MIN_VALUE ? -1 : packed & 255;
    }

    private MinecraftNativeSurfaceSnapshot(
            ChunkPos chunkPos,
            int baselineY,
            int[] worldYs,
            ResourceLocation[] blockKeys,
            ResourceLocation[][] surfaceStrata) {
        this(chunkPos, baselineY, worldYs, blockKeys, surfaceStrata, edgePaddedProviderHeightHalo(worldYs));
    }

    private MinecraftNativeSurfaceSnapshot(
            ChunkPos chunkPos,
            int baselineY,
            int[] worldYs,
            ResourceLocation[] blockKeys,
            ResourceLocation[][] surfaceStrata,
            int[] providerHeightHalo) {
        this(chunkPos, baselineY, worldYs, blockKeys, surfaceStrata, providerHeightHalo, Map.of(),
                new int[SAMPLE_COUNT]);
    }

    private MinecraftNativeSurfaceSnapshot(
            ChunkPos chunkPos,
            int baselineY,
            int[] worldYs,
            ResourceLocation[] blockKeys,
            ResourceLocation[][] surfaceStrata,
            int[] providerHeightHalo,
            Map<SkyIslandWorldVolumeId, Integer> providerReliefDatums, int[] waterDepths) {
        this.chunkPos = Objects.requireNonNull(chunkPos, "chunkPos");
        this.waterDepths = waterDepths.clone();
        this.baselineY = baselineY;
        if (worldYs.length != SAMPLE_COUNT || blockKeys.length != SAMPLE_COUNT) {
            throw new IllegalArgumentException("native surface snapshot must contain exactly 256 columns");
        }
        if (surfaceStrata.length != SAMPLE_COUNT) {
            throw new IllegalArgumentException("native surface strata must contain exactly 256 columns");
        }
        if (providerHeightHalo.length != PROVIDER_HEIGHT_HALO_SAMPLE_COUNT) {
            throw new IllegalArgumentException("provider height halo must include the chunk and the profile-filter border");
        }
        this.worldYs = Arrays.copyOf(worldYs, worldYs.length);
        this.blockKeys = Arrays.copyOf(blockKeys, blockKeys.length);
        this.surfaceStrata = new ResourceLocation[SAMPLE_COUNT][SURFACE_STRATA_DEPTH];
        for (int index = 0; index < SAMPLE_COUNT; index++) {
            if (surfaceStrata[index].length != SURFACE_STRATA_DEPTH) {
                throw new IllegalArgumentException("native surface strata column has an unexpected depth");
            }
            this.surfaceStrata[index] = Arrays.copyOf(surfaceStrata[index], SURFACE_STRATA_DEPTH);
        }
        this.providerHeightHalo = Arrays.copyOf(providerHeightHalo, providerHeightHalo.length);
        this.providerReliefDatums = Map.copyOf(
                Objects.requireNonNull(providerReliefDatums, "providerReliefDatums"));
    }

    static MinecraftNativeSurfaceSnapshot capture(
            ChunkAccess chunk,
            NoiseBasedChunkGenerator generator,
            RandomState randomState) {
        Objects.requireNonNull(chunk, "chunk");
        Objects.requireNonNull(generator, "generator");
        Objects.requireNonNull(randomState, "randomState");
        int baselineY = providerTerrainDatumY(generator, chunk, randomState);
        int[] worldYs = new int[SAMPLE_COUNT];
        Arrays.fill(worldYs, Integer.MIN_VALUE);
        ResourceLocation[] blockKeys = new ResourceLocation[SAMPLE_COUNT];
        ResourceLocation[][] surfaceStrata = emptySurfaceStrata();
        for (int localZ = 0; localZ < CHUNK_WIDTH; localZ++) {
            int worldZ = chunk.getPos().getMinBlockZ() + localZ;
            for (int localX = 0; localX < CHUNK_WIDTH; localX++) {
                int worldX = chunk.getPos().getMinBlockX() + localX;
                NoiseColumn column = generator.getBaseColumn(worldX, worldZ, chunk, randomState);
                int index = index(localX, localZ);
                int layer = 0;
                for (int worldY = chunk.getMaxBuildHeight() - 1;
                        worldY >= chunk.getMinBuildHeight() && layer < SURFACE_STRATA_DEPTH;
                        worldY--) {
                    BlockState state = column.getBlock(worldY);
                    if (state.isAir() || !state.getFluidState().isEmpty()) {
                        if (layer > 0) {
                            break;
                        }
                        continue;
                    }
                    ResourceLocation key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
                    if (key == null || SkyforgeMinecraftBlockPalette.AIR.equals(key)) {
                        if (layer > 0) {
                            break;
                        }
                        continue;
                    }
                    if (layer > 0 && !isNativeSurfaceMantle(state, key)) {
                        break;
                    }
                    if (layer == 0) {
                        worldYs[index] = worldY;
                        blockKeys[index] = key;
                    }
                    surfaceStrata[index][layer++] = key;
                }
            }
        }
        return new MinecraftNativeSurfaceSnapshot(chunk.getPos(), baselineY, worldYs, blockKeys, surfaceStrata);
    }

    /**
     * Captures the selected provider's actual surface-rule result without exposing temporary
     * provider terrain to the live chunk region.
     *
     * <p>The provider's chunk-level density fill and {@code buildSurface} pipeline run against a
     * detached in-memory chunk using the live worldgen biome, structure, seed, and noise context.
     * Only the immutable top-column profile escapes.
     */
    static MinecraftNativeSurfaceSnapshot captureProviderSurface(
            WorldGenRegion level,
            StructureManager structureManager,
            ChunkAccess targetChunk,
            NoiseBasedChunkGenerator generator,
            RandomState randomState,
            List<SkyIslandWorldVolume> candidateVolumes) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(structureManager, "structureManager");
        Objects.requireNonNull(targetChunk, "targetChunk");
        Objects.requireNonNull(generator, "generator");
        Objects.requireNonNull(randomState, "randomState");
        Objects.requireNonNull(candidateVolumes, "candidateVolumes");

        if (SkyforgeClusterSummits.enabled() && candidateVolumes.size() == 1) {
            var owner = candidateVolumes.getFirst().id();
            // Bounds include large empty corners. No solid column means the
            // top adapter has nowhere to place a provider sample. Preserve
            // the normal snapshot lifecycle for fresh and resumed chunks.
            if (!hasIslandColumn(owner, targetChunk.getPos())) {
                SkyforgeRuntimePerformanceMetrics.recordSample("terrain.providerSnapshot.emptyFootprint", 1);
                int[] absent = new int[SAMPLE_COUNT];
                Arrays.fill(absent, Integer.MIN_VALUE);
                return new MinecraftNativeSurfaceSnapshot(targetChunk.getPos(), generator.getSeaLevel() - 1,
                        absent, new ResourceLocation[SAMPLE_COUNT], emptySurfaceStrata());
            }
            var selection = SkyforgeClusterSummits.select(randomState, generator.getSeaLevel() - 1,
                    (x, z) -> generator.getBaseHeight(x, z,
                            net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, level, randomState) - 1);
            var source = selection.source(targetChunk.getPos(), owner.groupOrdinal());
            var tile = SkyforgeNeoForge1211BiomePopulationDevRuntime.takeForecastTile(owner, generator, randomState, source);
            if (tile == null)
                tile = cachedProviderSurfaceChunk(level, structureManager, source, generator, randomState);
            // Only the western mixed profiles are revisited by the eastern
            // cluster. Do not retain one-use snapshots ahead of those tiles.
            if (SkyforgeAlphaClusterCatalog.regionalPairEnabled())
                tile.regionalReuse = owner.groupOrdinal() >= 2 && owner.groupOrdinal() < 5;
            // This path consumes the raw height, never the filtered halo. Re-key immutable
            // samples for the destination without publishing destination coordinates in the cache.
            var result = new MinecraftNativeSurfaceSnapshot(targetChunk.getPos(), tile.baselineY, tile.worldYs,
                    tile.blockKeys, tile.surfaceStrata, tile.providerHeightHalo,
                    Map.of(owner, generator.getSeaLevel() - 1), tile.waterDepths);
            result.waterBiomes = tile.waterBiomes;
            result.caveSample = tile.caveSample;
            result.geology = tile.geology;
            if (tile.geology != null)
                result.geologyShift = SkyforgeClusterSummits.water(owner.groupOrdinal()) - (generator.getSeaLevel() - 1);
            result.seaLevel = generator.getSeaLevel();
            result.summitRise = selection.site(owner.groupOrdinal()).height() - (result.seaLevel - 1);
            result.formationHalo = new int[PROVIDER_HEIGHT_HALO_SAMPLE_COUNT];
            for (int i = 0; i < SAMPLE_COUNT; i++)
                result.formationHalo[profileHeightIndex(i & 15, i >> 4)] = tile.formationTile[i + SAMPLE_COUNT];
            return result;
        }

        long stageStart = SkyforgeRuntimePerformanceMetrics.start();
        MinecraftNativeSurfaceSnapshot captured = cachedProviderSurfaceChunk(
                level, structureManager, targetChunk.getPos(), generator, randomState);
        SkyforgeRuntimePerformanceMetrics.recordSince("terrain.providerSnapshot.surfaceChunkLookup", stageStart);
        stageStart = SkyforgeRuntimePerformanceMetrics.start();
        Map<SkyIslandWorldVolumeId, Integer> reliefDatums = new HashMap<>();
        for (SkyIslandWorldVolume volume : candidateVolumes) {
            reliefDatums.put(
                    volume.id(),
                    providerIslandTerrainDatumY(level, generator, randomState, volume));
        }
        MinecraftNativeSurfaceSnapshot withHalo =
                captured.withProviderHeightHalo(level, structureManager, generator, randomState, reliefDatums);
        SkyforgeRuntimePerformanceMetrics.recordSince("terrain.providerSnapshot.heightHalo", stageStart);
        return withHalo;
    }

    private MinecraftNativeSurfaceSnapshot withProviderHeightHalo(
            WorldGenRegion level,
            StructureManager structureManager,
            NoiseBasedChunkGenerator generator,
            RandomState randomState,
            Map<SkyIslandWorldVolumeId, Integer> providerReliefDatums) {
        int[] hydro = new int[PROVIDER_HEIGHT_HALO_SAMPLE_COUNT];
        int[] heightHalo = sampleProviderHeightHalo(
                chunkPos,
                (worldX, worldZ) -> cachedProviderSurfaceHeight(
                        level, structureManager, generator, randomState, worldX, worldZ, hydro,
                        profileHeightIndex(worldX - chunkPos.getMinBlockX(), worldZ - chunkPos.getMinBlockZ())));
        var result = new MinecraftNativeSurfaceSnapshot(
                chunkPos,
                baselineY,
                worldYs,
                blockKeys,
                surfaceStrata,
                heightHalo,
                providerReliefDatums, waterDepths);
        result.caveSample = caveSample;
        result.formationHalo = hydro;
        result.seaLevel = generator.getSeaLevel();
        result.waterBiomes = waterBiomes;
        return result;
    }

    int formationCut(int x, int z, int top, int minimum, double influence, int datum, double boundary,
            boolean corridor) {
        if (formationHalo != null && corridor) return SkyforgeClusterFormation.corridorCut(formationHalo,
                profileHeightIndex(x, z), PROFILE_FILTER_WIDTH, top, minimum, influence, datum, boundary);
        return formationHalo == null ? 0 : SkyforgeClusterFormation.cut(formationHalo,
                profileHeightIndex(x, z), PROFILE_FILTER_WIDTH, top, minimum, influence, datum, boundary);
    }

    /** Samples the complete filter window through one world-coordinate terrain source. */
    static int[] sampleProviderHeightHalo(
            ChunkPos chunkPos,
            ProviderSurfaceHeightSampler sampler) {
        Objects.requireNonNull(chunkPos, "chunkPos");
        Objects.requireNonNull(sampler, "sampler");
        int[] halo = new int[PROVIDER_HEIGHT_HALO_SAMPLE_COUNT];
        Arrays.fill(halo, Integer.MIN_VALUE);
        for (int localZ = -PROFILE_SAMPLE_HALO_RADIUS; localZ < CHUNK_WIDTH + PROFILE_SAMPLE_HALO_RADIUS; localZ++) {
            for (int localX = -PROFILE_SAMPLE_HALO_RADIUS; localX < CHUNK_WIDTH + PROFILE_SAMPLE_HALO_RADIUS; localX++) {
                int worldX = chunkPos.getMinBlockX() + localX;
                int worldZ = chunkPos.getMinBlockZ() + localZ;
                halo[profileHeightIndex(localX, localZ)] = sampler.surfaceY(worldX, worldZ);
            }
        }
        return halo;
    }

    @FunctionalInterface
    interface ProviderSurfaceHeightSampler {
        int surfaceY(int worldX, int worldZ);
    }

    private static int[] edgePaddedProviderHeightHalo(int[] worldYs) {
        if (worldYs.length != SAMPLE_COUNT) {
            throw new IllegalArgumentException("provider profile must contain exactly 256 chunk columns");
        }
        int[] halo = new int[PROVIDER_HEIGHT_HALO_SAMPLE_COUNT];
        Arrays.fill(halo, Integer.MIN_VALUE);
        for (int localZ = -PROFILE_SAMPLE_HALO_RADIUS; localZ < CHUNK_WIDTH + PROFILE_SAMPLE_HALO_RADIUS; localZ++) {
            for (int localX = -PROFILE_SAMPLE_HALO_RADIUS; localX < CHUNK_WIDTH + PROFILE_SAMPLE_HALO_RADIUS; localX++) {
                int clampedX = Math.max(0, Math.min(CHUNK_WIDTH - 1, localX));
                int clampedZ = Math.max(0, Math.min(CHUNK_WIDTH - 1, localZ));
                halo[profileHeightIndex(localX, localZ)] = worldYs[index(clampedX, clampedZ)];
            }
        }
        return halo;
    }

    private static int firstSolidSurfaceY(NoiseColumn column, int minimumY, int maximumY) {
        for (int worldY = maximumY - 1; worldY >= minimumY; worldY--) {
            BlockState state = column.getBlock(worldY);
            if (!state.isAir() && state.getFluidState().isEmpty()) {
                return worldY;
            }
        }
        return Integer.MIN_VALUE;
    }

    static int profileHeightIndex(int localX, int localZ) {
        return localX + PROFILE_SAMPLE_HALO_RADIUS
                + PROFILE_FILTER_WIDTH * (localZ + PROFILE_SAMPLE_HALO_RADIUS);
    }

    /** Uses a chunk-seam-safe weighted neighborhood to soften sharp provider relief transitions. */
    int smoothedProviderSurfaceY(int localX, int localZ) {
        if (localX < 0 || localX >= CHUNK_WIDTH || localZ < 0 || localZ >= CHUNK_WIDTH) {
            throw new IllegalArgumentException("local surface coordinate must be inside one chunk");
        }
        return smoothedProviderSurfaceY(providerHeightHalo, localX, localZ);
    }

    static int smoothedProviderSurfaceY(int[] providerHeightHalo, int localX, int localZ) {
        return (int) Math.round(filteredHeight(providerHeightHalo, localX, localZ));
    }

    double filteredHeight(int localX, int localZ) {
        return filteredHeight(providerHeightHalo, localX, localZ);
    }

    private static double filteredHeight(int[] providerHeightHalo, int localX, int localZ) {
        int weightedHeight = 0;
        int totalWeight = 0;
        int sampleCount = 0;
        for (int deltaZ = -PROFILE_FILTER_RADIUS; deltaZ <= PROFILE_FILTER_RADIUS; deltaZ++) {
            for (int deltaX = -PROFILE_FILTER_RADIUS; deltaX <= PROFILE_FILTER_RADIUS; deltaX++) {
                int height = providerHeightHalo[profileHeightIndex(localX + deltaX, localZ + deltaZ)];
                if (height == Integer.MIN_VALUE) {
                    continue;
                }
                // A triangular 15x15 kernel softens block-scale ledges while preserving broad
                // mountain forms. Every sample comes from the same world-coordinate terrain source.
                int axisWeightX = PROFILE_FILTER_RADIUS + 1 - Math.abs(deltaX);
                int axisWeightZ = PROFILE_FILTER_RADIUS + 1 - Math.abs(deltaZ);
                int weight = axisWeightX * axisWeightZ;
                weightedHeight += height * weight;
                totalWeight += weight;
                sampleCount++;
            }
        }
        int centerHeight = providerHeightHalo[profileHeightIndex(localX, localZ)];
        if (sampleCount < 5) {
            // Sparse/no-surface neighborhoods are common in fixtures and must not invent a
            // smoothed value from a handful of unrelated columns.
            return centerHeight;
        }
        return weightedHeight / (double) totalWeight;
    }

    private static final int PROVIDER_ISLAND_DATUM_GRID_INTERVALS = 8;

    /**
     * Uses a deterministic provider-height median sampled across the island's horizontal bounds.
     *
     * <p>A tiny anchor neighborhood can land entirely on a Tectonic summit and make ordinary
     * lower terrain look like a large negative basin. Sampling a fixed grid across the island
     * footprint makes the datum represent broad local terrain instead of one anchor feature.
     */
    private static int providerIslandTerrainDatumY(
            WorldGenRegion level,
            NoiseBasedChunkGenerator generator,
            RandomState randomState,
            SkyIslandWorldVolume volume) {
        SkyIslandWorldVolumeId volumeId = volume.id();
        return PROVIDER_ISLAND_TERRAIN_DATUMS.computeIfAbsent(
                new ProviderIslandDatumKey(generator, randomState, volumeId),
                ignored -> {
                    var bounds = volume.bounds();
                    int minimumX = (int) Math.ceil(bounds.minimumX());
                    int maximumX = (int) Math.floor(bounds.maximumX());
                    int minimumZ = (int) Math.ceil(bounds.minimumZ());
                    int maximumZ = (int) Math.floor(bounds.maximumZ());
                    int[] sampleXs = providerIslandDatumSampleCoordinates(
                            minimumX, maximumX, PROVIDER_ISLAND_DATUM_GRID_INTERVALS);
                    int[] sampleZs = providerIslandDatumSampleCoordinates(
                            minimumZ, maximumZ, PROVIDER_ISLAND_DATUM_GRID_INTERVALS);
                    int[] heights = new int[sampleXs.length * sampleZs.length];
                    int sample = 0;
                    for (int worldZ : sampleZs) {
                        for (int worldX : sampleXs) {
                            NoiseColumn column = generator.getBaseColumn(worldX, worldZ, level, randomState);
                            heights[sample++] = firstSolidSurfaceY(
                                    column, level.getMinBuildHeight(), level.getMaxBuildHeight());
                        }
                    }
                    return medianProviderTerrainDatumY(heights, generator.getSeaLevel());
                });
    }

    static int[] providerIslandDatumSampleCoordinates(int minimum, int maximum, int requestedIntervals) {
        if (maximum < minimum) {
            throw new IllegalArgumentException("datum sample maximum must be at least the minimum");
        }
        if (requestedIntervals <= 0) {
            throw new IllegalArgumentException("datum sample intervals must be positive");
        }
        int intervalCount = Math.min(requestedIntervals, maximum - minimum);
        if (intervalCount == 0) {
            return new int[] {minimum};
        }
        int[] coordinates = new int[intervalCount + 1];
        for (int index = 0; index <= intervalCount; index++) {
            coordinates[index] = minimum + (int) Math.round(
                    (maximum - (double) minimum) * index / intervalCount);
        }
        return coordinates;
    }

    static int medianProviderTerrainDatumY(int[] providerHeights, int fallbackY) {
        Objects.requireNonNull(providerHeights, "providerHeights");
        int[] samples = Arrays.stream(providerHeights)
                .filter(height -> height != Integer.MIN_VALUE)
                .toArray();
        if (samples.length == 0) {
            return fallbackY;
        }
        Arrays.sort(samples);
        int upper = samples.length / 2;
        if ((samples.length & 1) == 1) {
            return samples[upper];
        }
        return (int) Math.round((samples[upper - 1] + (double) samples[upper]) * 0.5d);
    }

    /** Uses a cached, world-fixed minimum origin profile as the provider-relative datum. */
    private static int providerTerrainDatumY(
            NoiseBasedChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            RandomState randomState) {
        return PROVIDER_TERRAIN_DATUMS.computeIfAbsent(
                new ProviderDatumKey(generator, randomState),
                ignored -> calculateProviderTerrainDatumY(generator, level, randomState));
    }

    private static int calculateProviderTerrainDatumY(
            NoiseBasedChunkGenerator generator,
            net.minecraft.world.level.LevelHeightAccessor level,
            RandomState randomState) {
        int[] originChunkSurfaceYs = new int[SAMPLE_COUNT];
        int originChunkSamples = 0;
        for (int worldZ = 0; worldZ < CHUNK_WIDTH; worldZ++) {
            for (int worldX = 0; worldX < CHUNK_WIDTH; worldX++) {
                NoiseColumn column = generator.getBaseColumn(worldX, worldZ, level, randomState);
                for (int worldY = level.getMaxBuildHeight() - 1;
                        worldY >= level.getMinBuildHeight();
                        worldY--) {
                    BlockState state = column.getBlock(worldY);
                    if (!state.isAir() && state.getFluidState().isEmpty()) {
                        originChunkSurfaceYs[originChunkSamples++] = worldY;
                        break;
                    }
                }
            }
        }
        if (originChunkSamples == 0) {
            return generator.getSeaLevel();
        }
        Arrays.sort(originChunkSurfaceYs, 0, originChunkSamples);
        // Keep the fixed origin profile's minimum as a zero datum. This lets the provider's
        // sampled relief lift the authored cap while bounding low-source outliers with the
        // adapter's 64-block rise limit.
        return originChunkSurfaceYs[0];
    }

    private static boolean hasIslandColumn(SkyIslandWorldVolumeId owner, ChunkPos chunk) {
        for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++)
            for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++)
                if (SkyforgeNeoForge1211SurfaceStage.integerSolidRange(owner, x, z).isPresent()) return true;
        return false;
    }

    record SourceInputs(net.minecraft.world.level.LevelHeightAccessor height,
            net.minecraft.core.RegistryAccess registries, net.minecraft.world.level.biome.BiomeManager biomes,
            long seed, StructureManager structures) {
        static SourceInputs capture(net.minecraft.world.level.WorldGenLevel level, StructureManager structures) {
            return new SourceInputs(net.minecraft.world.level.LevelHeightAccessor.create(
                    level.getMinBuildHeight(), level.getHeight()), level.registryAccess(),
                    level.getBiomeManager(), level.getSeed(), structures);
        }
    }

    // Read a completed western sample without touching the destination or changing cache lifetime.
    static MinecraftNativeSurfaceSnapshot priorSurface(SourceInputs inputs,
            NoiseBasedChunkGenerator generator, RandomState state, ChunkPos source) {
        return PROVIDER_SURFACE_CHUNKS.get(new ProviderSurfaceChunkKey(generator, state,
                inputs.height().getMinBuildHeight(), inputs.height().getMaxBuildHeight(), source.x, source.z));
    }

    static MinecraftNativeSurfaceSnapshot forecastSurface(SourceInputs inputs,
            NoiseBasedChunkGenerator generator, RandomState state, ChunkPos source) {
        if (!SkyforgeClusterSummits.enabled() || !SkyforgeAutomatedAcceptanceHarness.serverMode())
            throw new IllegalStateException("Detached forecast requires remote acceptance terrain");
        return generateProviderSurfaceChunk(inputs, null, source, generator, state);
    }

    private static MinecraftNativeSurfaceSnapshot cachedProviderSurfaceChunk(
            WorldGenRegion level,
            StructureManager structureManager,
            ChunkPos chunkPos,
            NoiseBasedChunkGenerator generator,
            RandomState randomState) {
        ProviderSurfaceChunkKey key = providerSurfaceChunkKey(level, chunkPos, generator, randomState);
        java.util.concurrent.atomic.AtomicBoolean created = new java.util.concurrent.atomic.AtomicBoolean();
        MinecraftNativeSurfaceSnapshot captured = PROVIDER_SURFACE_CHUNKS.computeIfAbsent(
                key,
                ignored -> {
                    created.set(true);
                    return generateProviderSurfaceChunk(
                            SourceInputs.capture(level, structureManager), level, chunkPos, generator, randomState);
                });
        SkyforgeRuntimePerformanceMetrics.recordSample(
                created.get()
                        ? "terrain.providerSnapshot.surfaceChunkCacheMisses"
                        : "terrain.providerSnapshot.surfaceChunkCacheHits",
                1);
        PROVIDER_HEIGHT_CHUNKS.putIfAbsent(key, captured.formationTile);
        trimProviderHeightChunks();
        if (created.get()) {
            trimProviderSurfaceChunks();
        }
        return captured;
    }

    private static MinecraftNativeSurfaceSnapshot generateProviderSurfaceChunk(
            SourceInputs inputs, WorldGenRegion region,
            ChunkPos chunkPos,
            NoiseBasedChunkGenerator generator,
            RandomState randomState) {
        var level = inputs.height();
        var structureManager = inputs.structures();
        ProtoChunk providerChunk = new ProtoChunk(chunkPos, UpgradeData.EMPTY, level,
                inputs.registries().registryOrThrow(Registries.BIOME), null);
        boolean remote = SkyforgeClusterSummits.enabled();
        Blender blender = remote ? Blender.empty() : Blender.of(Objects.requireNonNull(region));
        if (remote) {
            // A remote source must never query structure starts in the destination region.
            var settings = generator.generatorSettings().value();
            var lava = new net.minecraft.world.level.levelgen.Aquifer.FluidStatus(-54,
                    net.minecraft.world.level.block.Blocks.LAVA.defaultBlockState());
            var fluid = new net.minecraft.world.level.levelgen.Aquifer.FluidStatus(settings.seaLevel(), settings.defaultFluid());
            providerChunk.getOrCreateNoiseChunk(chunk -> net.minecraft.world.level.levelgen.NoiseChunk.forChunk(
                    chunk, randomState, SkyforgeNativeCarverCursor.EMPTY_STRUCTURE_DENSITY, settings,
                    (x, y, z) -> y < Math.min(-54, settings.seaLevel()) ? lava : fluid, blender));
        }
        long stageStart = SkyforgeRuntimePerformanceMetrics.start();
        generator.createBiomes(randomState, blender, structureManager, providerChunk).join();
        SkyforgeRuntimePerformanceMetrics.recordSince("terrain.providerSnapshot.createBiomes", stageStart);
        stageStart = SkyforgeRuntimePerformanceMetrics.start();
        generator.fillFromNoise(blender, randomState, structureManager, providerChunk).join();
        SkyforgeRuntimePerformanceMetrics.recordSince("terrain.providerSnapshot.fillFromNoise", stageStart);
        var sample = remote ? null : SkyforgeClusterProviderCaveSurvey.observe(providerChunk, generator);
        if (SkyforgeClusterSummits.hub()) {
            sample = SkyforgeClusterProviderCaveSurvey.capture(providerChunk, generator);
        }
        var tile = Boolean.getBoolean(SkyforgeNeoForge1211DevRuntime.ALPHA_CLUSTER_REVIEW_PROPERTY)
                ? captureProviderSurfaceHeights(providerChunk, scanCeiling(providerChunk)) : new int[SAMPLE_COUNT];
        stageStart = SkyforgeRuntimePerformanceMetrics.start();
        if (remote) {
            // Surface rules revisit the same quart many times. Keep the exact
            // provider sampler (including the halo), scoped to this one build.
            var biomes = new HashMap<Long, net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>>();
            var sampler = randomState.sampler();
            var source = generator.getBiomeSource();
            var sourceBiomes = inputs.biomes().withDifferentSource((x, y, z) ->
                    biomes.computeIfAbsent(BlockPos.asLong(x, y, z),
                            ignored -> source.getNoiseBiome(x, y, z, sampler)));
            generator.buildSurface(providerChunk, new net.minecraft.world.level.levelgen.WorldGenerationContext(generator, level),
                    randomState, structureManager, sourceBiomes, inputs.registries().registryOrThrow(Registries.BIOME), blender);
            SkyforgeRuntimePerformanceMetrics.recordSample("terrain.providerSnapshot.surfaceQuartSamples", biomes.size());
        } else {
            generator.buildSurface(Objects.requireNonNull(region), structureManager, randomState, providerChunk);
        }
        SkyforgeRuntimePerformanceMetrics.recordSince("terrain.providerSnapshot.buildSurface", stageStart);
        // Noise supplies the accepted cavities. Surface rules can still replace the host rock.
        stageStart = SkyforgeRuntimePerformanceMetrics.start();
        MinecraftNativeSurfaceSnapshot captured = capture(
                providerChunk,
                providerTerrainDatumY(generator, level, randomState), scanCeiling(providerChunk));
        captured.caveSample = sample;
        if (SkyforgeClusterSummits.hub())
            captured.geology = SkyforgeClusterGeology.capture(providerChunk, generator.getMinY(), generator.getGenDepth());
        if (tile.length > SAMPLE_COUNT && (remote || SkyforgeAutomatedAcceptanceHarness.serverMode())) {
            captured.waterBiomes = new byte[SAMPLE_COUNT];
            for (int i = 0; i < SAMPLE_COUNT; i++) {
                if (tile[i] == Integer.MIN_VALUE) {
                    captured.waterBiomes[i] = -1;
                    continue;
                }
                // Detached protochunks have populated sections after createBiomes().join()
                // but do not advance through the live chunk status pipeline.
                int y = Math.min(tile[i] + 1, providerChunk.getMaxBuildHeight() - 1);
                var biome = providerChunk.getSection(providerChunk.getSectionIndex(y))
                        .getNoiseBiome((i & 15) >> 2, (y & 15) >> 2, i >> 6);
                if (biome.is(net.minecraft.tags.BiomeTags.IS_RIVER)) captured.waterBiomes[i] = 1;
                else if (biome.is(net.minecraft.tags.BiomeTags.IS_OCEAN)) captured.waterBiomes[i] = 2;
            }
        }
        // Preserve the existing post-surface profile for relief smoothing.
        System.arraycopy(captured.worldYs, 0, tile, 0, SAMPLE_COUNT);
        captured.formationTile = tile;
        SkyforgeRuntimePerformanceMetrics.recordSince("terrain.providerSnapshot.captureSurface", stageStart);
        if (SkyforgeClusterSummits.hub() && sample != null) {
            long started = SkyforgeRuntimePerformanceMetrics.start();
            SkyforgeClusterSourceCarvers.capture(inputs, generator, randomState, providerChunk, sample);
            SkyforgeRuntimePerformanceMetrics.recordSince("terrain.providerSnapshot.carvers", started);
        }
        return captured;
    }

    private static int cachedProviderSurfaceHeight(
            WorldGenRegion level,
            StructureManager structureManager,
            NoiseBasedChunkGenerator generator,
            RandomState randomState,
            int worldX,
            int worldZ, int[] hydro, int haloIndex) {
        SkyforgeRuntimePerformanceMetrics.recordSample(
                "terrain.providerSnapshot.providerSurfaceHeightSamples",
                1);
        ChunkPos sampleChunk = new ChunkPos(worldX >> 4, worldZ >> 4);
        ProviderSurfaceChunkKey key = providerSurfaceChunkKey(
                level, sampleChunk, generator, randomState);
        int[] heights = PROVIDER_HEIGHT_CHUNKS.get(key);
        boolean created = false;
        if (heights == null) {
            AtomicBoolean generated = new AtomicBoolean();
            heights = PROVIDER_HEIGHT_CHUNKS.computeIfAbsent(
                    key,
                    ignored -> {
                        generated.set(true);
                        return generateProviderHeightChunk(
                                level, structureManager, sampleChunk, generator, randomState);
                    });
            created = generated.get();
            if (created) {
                trimProviderHeightChunks();
            }
        }
        SkyforgeRuntimePerformanceMetrics.recordSample(
                created
                        ? "terrain.providerSnapshot.heightTileCacheMisses"
                        : "terrain.providerSnapshot.heightTileCacheHits",
                1);
        int index = (worldX & 15) + CHUNK_WIDTH * (worldZ & 15);
        hydro[haloIndex] = heights.length > SAMPLE_COUNT ? heights[index + SAMPLE_COUNT] : Integer.MIN_VALUE;
        return heights[index];
    }

    private static int[] generateProviderHeightChunk(
            WorldGenRegion level,
            StructureManager structureManager,
            ChunkPos chunkPos,
            NoiseBasedChunkGenerator generator,
            RandomState randomState) {
        ProtoChunk providerChunk = detachedProviderChunk(level, chunkPos);
        long stageStart = SkyforgeRuntimePerformanceMetrics.start();
        generator.fillFromNoise(
                        Blender.of(level), randomState, structureManager, providerChunk)
                .join();
        SkyforgeRuntimePerformanceMetrics.recordSince("terrain.providerSnapshot.fillFromNoise", stageStart);
        stageStart = SkyforgeRuntimePerformanceMetrics.start();
        int[] heights = captureProviderSurfaceHeights(providerChunk, scanCeiling(providerChunk));
        SkyforgeRuntimePerformanceMetrics.recordSince("terrain.providerSnapshot.captureHeightTile", stageStart);
        return heights;
    }

    // Detached chunks have no completed heightmap. Only skip sections marked entirely air,
    // recomputing the ceiling after surface rules have run.
    private static int scanCeiling(ProtoChunk chunk) {
        int index = chunk.getSections().length - 1;
        while (index >= 0 && chunk.getSection(index).hasOnlyAir()) index--;
        int ceiling = index < 0 ? chunk.getMinBuildHeight() - 1
                : chunk.getSectionYFromSectionIndex(index) * 16 + 15;
        SkyforgeRuntimePerformanceMetrics.recordSample("terrain.providerSnapshot.skippedSkyReads",
                (long) (chunk.getMaxBuildHeight() - 1 - ceiling) * SAMPLE_COUNT);
        return ceiling;
    }

    private static int[] captureProviderSurfaceHeights(ChunkAccess chunk, int maximumY) {
        boolean includeWater = Boolean.getBoolean(SkyforgeNeoForge1211DevRuntime.ALPHA_CLUSTER_REVIEW_PROPERTY);
        int[] heights = new int[includeWater ? SAMPLE_COUNT * 2 : SAMPLE_COUNT];
        Arrays.fill(heights, Integer.MIN_VALUE);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int localZ = 0; localZ < CHUNK_WIDTH; localZ++) {
            int worldZ = chunk.getPos().getMinBlockZ() + localZ;
            for (int localX = 0; localX < CHUNK_WIDTH; localX++) {
                int worldX = chunk.getPos().getMinBlockX() + localX;
                for (int worldY = maximumY; worldY >= chunk.getMinBuildHeight(); worldY--) {
                    BlockState state = chunk.getBlockState(cursor.set(worldX, worldY, worldZ));
                    if (!state.isAir() && state.getFluidState().isEmpty()) {
                        int index = index(localX, localZ);
                        heights[index] = worldY;
                        if (!includeWater) break;
                        int depth = 0;
                        while (depth < 255 && worldY + depth < maximumY
                                && chunk.getBlockState(cursor.set(worldX, worldY + depth + 1, worldZ))
                                        .is(net.minecraft.world.level.block.Blocks.WATER)) depth++;
                        heights[index + SAMPLE_COUNT] = (worldY << 8) | depth;
                        break;
                    }
                }
            }
        }
        return heights;
    }

    private static ProviderSurfaceChunkKey providerSurfaceChunkKey(
            WorldGenRegion level,
            ChunkPos chunkPos,
            NoiseBasedChunkGenerator generator,
            RandomState randomState) {
        return new ProviderSurfaceChunkKey(
                generator,
                randomState,
                level.getMinBuildHeight(),
                level.getMaxBuildHeight(),
                chunkPos.x,
                chunkPos.z);
    }

    private static void trimProviderSurfaceChunks() {
        if (PROVIDER_SURFACE_CHUNKS.size() <= MAX_CACHED_PROVIDER_SURFACE_CHUNKS
                || !TRIMMING_PROVIDER_SURFACE_CHUNKS.compareAndSet(false, true)) {
            return;
        }
        try {
            boolean regional = SkyforgeAlphaClusterCatalog.regionalPairEnabled();
            int targetSize = MAX_CACHED_PROVIDER_SURFACE_CHUNKS - (regional ? 32 : 256);
            if (regional) {
                for (var entry : PROVIDER_SURFACE_CHUNKS.entrySet()) {
                    if (PROVIDER_SURFACE_CHUNKS.size() <= targetSize) return;
                    if (!entry.getValue().regionalReuse)
                        PROVIDER_SURFACE_CHUNKS.remove(entry.getKey(), entry.getValue());
                }
            }
            var keys = PROVIDER_SURFACE_CHUNKS.keySet().iterator();
            while (PROVIDER_SURFACE_CHUNKS.size() > targetSize && keys.hasNext()) {
                PROVIDER_SURFACE_CHUNKS.remove(keys.next());
            }
        } finally {
            TRIMMING_PROVIDER_SURFACE_CHUNKS.set(false);
        }
    }

    private static void trimProviderHeightChunks() {
        if (PROVIDER_HEIGHT_CHUNKS.size() <= MAX_CACHED_PROVIDER_HEIGHT_CHUNKS
                || !TRIMMING_PROVIDER_HEIGHT_CHUNKS.compareAndSet(false, true)) {
            return;
        }
        try {
            int targetSize = MAX_CACHED_PROVIDER_HEIGHT_CHUNKS / 2;
            var keys = PROVIDER_HEIGHT_CHUNKS.keySet().iterator();
            while (PROVIDER_HEIGHT_CHUNKS.size() > targetSize && keys.hasNext()) {
                PROVIDER_HEIGHT_CHUNKS.remove(keys.next());
            }
        } finally {
            TRIMMING_PROVIDER_HEIGHT_CHUNKS.set(false);
        }
    }

    private record ProviderSurfaceChunkKey(
            NoiseBasedChunkGenerator generator,
            RandomState randomState,
            int minimumBuildHeight,
            int maximumBuildHeight,
            int chunkX,
            int chunkZ) {}

    private record ProviderDatumKey(NoiseBasedChunkGenerator generator, RandomState randomState) {}

    private record ProviderIslandDatumKey(
            NoiseBasedChunkGenerator generator,
            RandomState randomState,
            SkyIslandWorldVolumeId volumeId) {}

    /**
     * A detached ProtoChunk retains worldgen postprocessing marks without exposing provider
     * writes to the live region. Its biome registry and height range come from the same region.
     */
    private static ProtoChunk detachedProviderChunk(net.minecraft.world.level.ServerLevelAccessor level, ChunkPos chunkPos) {
        return new ProtoChunk(
                chunkPos,
                UpgradeData.EMPTY,
                level,
                level.registryAccess().registryOrThrow(Registries.BIOME),
                null);
    }

    static MinecraftNativeSurfaceSnapshot capture(ChunkAccess chunk) {
        return capture(chunk, 63);
    }

    static MinecraftNativeSurfaceSnapshot capture(ChunkAccess chunk, int baselineY) {
        return capture(chunk, baselineY, chunk.getMaxBuildHeight() - 1);
    }

    private static MinecraftNativeSurfaceSnapshot capture(ChunkAccess chunk, int baselineY, int maximumY) {
        Objects.requireNonNull(chunk, "chunk");
        var depths = new int[SAMPLE_COUNT];
        int[] worldYs = new int[SAMPLE_COUNT];
        Arrays.fill(worldYs, Integer.MIN_VALUE);
        ResourceLocation[] blockKeys = new ResourceLocation[SAMPLE_COUNT];
        ResourceLocation[][] surfaceStrata = emptySurfaceStrata();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int localZ = 0; localZ < CHUNK_WIDTH; localZ++) {
            int worldZ = chunk.getPos().getMinBlockZ() + localZ;
            for (int localX = 0; localX < CHUNK_WIDTH; localX++) {
                int worldX = chunk.getPos().getMinBlockX() + localX;
                int index = index(localX, localZ);
                int layer = 0;
                for (int worldY = maximumY;
                        worldY >= chunk.getMinBuildHeight() && layer < SURFACE_STRATA_DEPTH;
                        worldY--) {
                    BlockState state = chunk.getBlockState(cursor.set(worldX, worldY, worldZ));
                    if (state.isAir() || !state.getFluidState().isEmpty()) {
                        if (layer > 0) {
                            break;
                        }
                        continue;
                    }
                    ResourceLocation key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
                    if (key == null || SkyforgeMinecraftBlockPalette.AIR.equals(key)) {
                        if (layer > 0) {
                            break;
                        }
                        continue;
                    }
                    if (layer > 0 && !isNativeSurfaceMantle(state, key)) {
                        break;
                    }
                    if (layer == 0) {
                        worldYs[index] = worldY;
                        blockKeys[index] = key;
                        for (int h = worldY + 1; h <= maximumY; h++) {
                            if (!chunk.getBlockState(cursor.set(worldX, h, worldZ))
                                    .is(net.minecraft.world.level.block.Blocks.WATER)) break;
                            depths[index]++;
                        }
                    }
                    surfaceStrata[index][layer++] = key;
                }
            }
        }
        return new MinecraftNativeSurfaceSnapshot(chunk.getPos(), baselineY, worldYs, blockKeys, surfaceStrata,
                edgePaddedProviderHeightHalo(worldYs), Map.of(), depths);
    }

    boolean waterAboveBed(int x, int z) {
        return waterDepth(x, z) > 0;
    }

    int waterDepth(int x, int z) {
        return waterDepths[index(x, z)];
    }

    private static boolean isNativeSurfaceMantle(BlockState state, ResourceLocation key) {
        // Some focused tests run without datapack tags; retain the vanilla soils there while
        // allowing the live registry tags to admit modded dirt and sand materials.
        return state.is(BlockTags.DIRT)
                || state.is(BlockTags.SAND)
                || ("minecraft".equals(key.getNamespace()) && VANILLA_MANTLE_FALLBACKS.contains(key.getPath()));
    }

    private static ResourceLocation[][] emptySurfaceStrata() {
        ResourceLocation[][] strata = new ResourceLocation[SAMPLE_COUNT][SURFACE_STRATA_DEPTH];
        for (ResourceLocation[] column : strata) {
            Arrays.fill(column, null);
        }
        return strata;
    }

    /** Returns the most common non-fluid surface material produced by the selected provider. */
    ResourceLocation mostCommonSurfaceMaterial() {
        Map<ResourceLocation, Integer> counts = new HashMap<>();
        for (ResourceLocation blockKey : blockKeys) {
            if (blockKey != null) {
                counts.merge(blockKey, 1, Integer::sum);
            }
        }
        ResourceLocation mostCommon = null;
        int mostCommonCount = 0;
        for (var entry : counts.entrySet()) {
            int count = entry.getValue();
            if (count > mostCommonCount
                    || (count == mostCommonCount
                            && (mostCommon == null
                                    || entry.getKey().toString().compareTo(mostCommon.toString()) < 0))) {
                mostCommon = entry.getKey();
                mostCommonCount = count;
            }
        }
        return mostCommon;
    }

    boolean hasSurfaceMaterial(int localX, int localZ, ResourceLocation expected) {
        Objects.requireNonNull(expected, "expected");
        return surface(localX, localZ).map(NativeSurface::blockKey).filter(expected::equals).isPresent();
    }

    ChunkPos chunkPos() {
        return chunkPos;
    }

    int baselineY() {
        return baselineY;
    }

    int providerReliefDatumY(SkyIslandWorldVolumeId volumeId) {
        Objects.requireNonNull(volumeId, "volumeId");
        return providerReliefDatums.getOrDefault(volumeId, baselineY);
    }

    Optional<NativeSurface> surface(int localX, int localZ) {
        if (localX < 0 || localX >= CHUNK_WIDTH || localZ < 0 || localZ >= CHUNK_WIDTH) {
            throw new IllegalArgumentException("local surface coordinate must be inside one chunk");
        }
        int index = index(localX, localZ);
        ResourceLocation blockKey = blockKeys[index];
        return blockKey == null
                ? Optional.empty()
                : Optional.of(new NativeSurface(worldYs[index], blockKey));
    }

    private int surfaceY(int localX, int localZ) {
        if (localX < 0 || localX >= CHUNK_WIDTH || localZ < 0 || localZ >= CHUNK_WIDTH) {
            throw new IllegalArgumentException("local surface coordinate must be inside one chunk");
        }
        return worldYs[index(localX, localZ)];
    }


    Optional<ResourceLocation> surfaceStratum(int localX, int localZ, int depth) {
        if (localX < 0 || localX >= CHUNK_WIDTH || localZ < 0 || localZ >= CHUNK_WIDTH) {
            throw new IllegalArgumentException("local surface coordinate must be inside one chunk");
        }
        if (depth < 0 || depth >= SURFACE_STRATA_DEPTH) {
            throw new IllegalArgumentException("surface stratum depth is outside the captured profile");
        }
        return Optional.ofNullable(surfaceStrata[index(localX, localZ)][depth]);
    }

    record NativeSurface(int worldY, ResourceLocation blockKey) {
        NativeSurface {
            Objects.requireNonNull(blockKey, "blockKey");
        }
    }

    private static int index(int localX, int localZ) {
        return localX + CHUNK_WIDTH * localZ;
    }
}
