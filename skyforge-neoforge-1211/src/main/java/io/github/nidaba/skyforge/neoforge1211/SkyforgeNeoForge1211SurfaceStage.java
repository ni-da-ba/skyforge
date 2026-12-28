package io.github.nidaba.skyforge.neoforge1211;

import io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId;
import io.github.nidaba.skyforge.world.SkyIslandHydrologyRuntimeAuthorization;
import io.github.nidaba.skyforge.world.SurfaceFoundationAssessment;
import io.github.nidaba.skyforge.world.SurfaceFoundationRequirements;
import io.github.nidaba.skyforge.world.SurfaceSupportAssessment;
import io.github.nidaba.skyforge.world.SurfaceSupportRequirements;
import io.github.nidaba.skyforge.world.TerrainBoxObservation;
import io.github.nidaba.skyforge.world.TerrainBoxObservationRequirements;
import io.github.nidaba.skyforge.world.WorldBounds;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;

/** Runtime binding between compiled Skyforge terrain and the Minecraft 1.21.1 adapter. */
public final class SkyforgeNeoForge1211SurfaceStage {
    private static final AtomicReference<RuntimeBinding> ACTIVE = new AtomicReference<>();
    private static final AtomicReference<java.util.Set<Long>> READ_ONLY_HYDROLOGY =
            new AtomicReference<>();
    private static final int MAX_DEFERRED_MATERIALIZATION_COLUMNS_PER_QUANTUM = 32;

    private SkyforgeNeoForge1211SurfaceStage() {}

    /** Direct realization retained for isolated tests and callers without staged surface adaptation. */
    static Optional<MinecraftChunkWriteResult> realize(ChunkAccess chunk) {
        return realize(chunk, Optional.empty());
    }

    /**
     * Realizes Skyforge after native decoration while adapting exposed island tops from the native
     * terrain snapshot captured before that decoration began.
     */
    static Optional<MinecraftChunkWriteResult> realize(
            ChunkAccess chunk,
            MinecraftNativeSurfaceSnapshot nativeSurfaceSnapshot) {
        return realize(chunk, Optional.of(Objects.requireNonNull(nativeSurfaceSnapshot, "nativeSurfaceSnapshot")));
    }

    private static Optional<MinecraftChunkWriteResult> realize(
            ChunkAccess chunk,
            Optional<MinecraftNativeSurfaceSnapshot> nativeSurfaceSnapshot) {
        Objects.requireNonNull(chunk, "chunk");
        Objects.requireNonNull(nativeSurfaceSnapshot, "nativeSurfaceSnapshot");
        RuntimeBinding binding = ACTIVE.get();
        if (binding == null) {
            return Optional.empty();
        }

        long performanceStart = SkyforgeRuntimePerformanceMetrics.start();
        if (!binding.adapter().hasCandidateVolume(
                chunk.getPos(),
                chunk.getMinBuildHeight(),
                chunk.getHeight())) {
            SkyforgeRuntimePerformanceMetrics.recordSince("terrain.realizeNoCandidate", performanceStart);
            return Optional.of(new MinecraftChunkWriteResult(0, 0, 0));
        }

        // Physical admission is deliberately observed here, above the concrete writer and after
        // BASE_WORLD has completed. A deferred exact-volume write can therefore reuse the writer
        // without accidentally resurveying already-mutated terrain.
        SkyforgePhysicalVolumeAdmissionStage.observeBeforeRealization(chunk, nativeSurfaceSnapshot);
        if (!SkyforgePhysicalVolumeAdmissionStage.allowsDirectRealization(chunk)) {
            SkyforgeRuntimePerformanceMetrics.recordSince(
                    "terrain.plannedDirectProjectionSkipped",
                    performanceStart);
            return Optional.of(new MinecraftChunkWriteResult(0, 0, 0));
        }

        SkyforgeNeoForge1211IsolationDevRuntime.Proof isolationProof =
                SkyforgeNeoForge1211IsolationDevRuntime.captureBeforeSkyforge(chunk);
        long stageStart = SkyforgeRuntimePerformanceMetrics.start();
        int providerRise = binding.nativeSurfaceTopAdapter().isPresent()
                ? MinecraftNativeSurfaceTopAdapter.MAX_PROVIDER_SURFACE_RISE_BLOCKS
                : 0;
        VerticalRange materializationRange = boundedMaterializationRange(binding, chunk, providerRise);
        SkyforgeRuntimePerformanceMetrics.recordSample(
                "terrain.realize.materializationVerticalSamples",
                materializationRange.height());
        var interior = binding.clusterGround() != null && SkyforgeClusterSummits.hub()
                && nativeSurfaceSnapshot.map(s -> s.geology).isPresent() ? new java.util.BitSet() : null;
        MinecraftChunkMaterialization materialization = binding.adapter().materialize(
                chunk.getPos(),
                materializationRange.minimumY(),
                materializationRange.height(), interior);
        SkyforgeRuntimePerformanceMetrics.recordSince("terrain.realize.materialize", stageStart);
        Map<Long, SkyIslandWorldVolumeId> providerWriteClaims = Map.of();
        int[] referenceTops = binding.clusterGround() == null ? null : new int[256];
        var comparison = referenceTops != null && SkyforgeAutomatedAcceptanceHarness.enabled()
                ? new SkyforgeSurfaceComparison() : null;
        if (referenceTops != null) java.util.Arrays.fill(referenceTops, Integer.MIN_VALUE);
        stageStart = SkyforgeRuntimePerformanceMetrics.start();
        if (binding.nativeSurfaceTopAdapter().isPresent()) {
            var adapter = binding.nativeSurfaceTopAdapter().orElseThrow();
            if (nativeSurfaceSnapshot.isPresent()) {
                var profile = adapter.adaptTerrainProfile(
                        nativeSurfaceSnapshot.orElseThrow(),
                        materialization,
                        binding.adapter(),
                        binding.clusterGround() == null ? null
                                : SkyforgeNeoForge1211DevRuntime.catalog().volumes().get(1).id(), referenceTops, comparison);
                materialization = profile.materialization();
                providerWriteClaims = profile.providerWriteClaims();
            } else {
                materialization = adapter.adapt(chunk, materialization);
            }
        }
        SkyforgeRuntimePerformanceMetrics.recordSince("terrain.realize.adaptSurface", stageStart);
        SkyforgeClusterGeology.Transfer transfer = null;
        if (interior != null) {
            stageStart = SkyforgeRuntimePerformanceMetrics.start();
            var snapshot = nativeSurfaceSnapshot.orElseThrow();
            transfer = snapshot.geology.apply(materialization, interior, snapshot.geologyShift);
            materialization = transfer.terrain();
            SkyforgeRuntimePerformanceMetrics.recordSince("terrain.realize.geology", stageStart);
        }
        stageStart = SkyforgeRuntimePerformanceMetrics.start();
        boolean exactAdmissionFastPath =
                SkyforgePhysicalVolumeAdmissionStage.canUseExactDirectWriteFastPath(
                        chunk,
                        materialization.minimumY(),
                        materialization.height(),
                        providerWriteClaims);
        SkyforgeRuntimePerformanceMetrics.recordSince(
                "terrain.realize.exactAdmissionProof", stageStart);
        SkyforgeRuntimePerformanceMetrics.recordSample(
                "terrain.realizeExactAdmissionFastPath",
                exactAdmissionFastPath ? 1L : 0L);
        stageStart = SkyforgeRuntimePerformanceMetrics.start();
        MinecraftChunkWriteResult result;
        var written = binding.clusterGround() == null ? null : new java.util.BitSet();
        if (written != null) {
            result = binding.writer().writeClusterOverlay(
                    chunk, materialization, providerWriteClaims, !exactAdmissionFastPath, written);
        } else if (exactAdmissionFastPath && providerWriteClaims.isEmpty()) {
            result = binding.writer().writeAdmittedExactSolidOverlay(chunk, materialization);
        } else if (exactAdmissionFastPath) {
            result = binding.writer().writeAdmittedProviderTerrainOverlay(
                    chunk, materialization, providerWriteClaims);
        } else {
            result = binding.writer().writeProviderTerrainOverlay(
                    chunk, materialization, providerWriteClaims);
        }
        SkyforgeRuntimePerformanceMetrics.recordSince("terrain.realize.writeProviderOverlay", stageStart);
        if (binding.clusterGround() != null) {
            var candidates = binding.adapter().candidateVolumes(chunk);
            if (candidates.size() != 1) {
                throw new IllegalStateException("ambiguous alpha review footprint at " + chunk.getPos());
            }
            var ground = new SkyforgeClusterGround(candidates.getFirst().id(), materialization, result, written,
                    nativeSurfaceSnapshot, referenceTops);
            ground.comparison = comparison;
            if (transfer != null) ground.geology = transfer.confirm(chunk, written);
            var owner = candidates.getFirst().id();
            if (SkyforgeNeoForge1211BiomePopulationDevRuntime.earlyCaveFixture(owner))
                SkyforgeClusterEarlyCave.carve(chunk, ground, owner);
            binding.clusterGround().put(chunk.getPos().toLong(), ground);
        }
        applyHydrology(chunk, binding);
        SkyforgeNeoForge1211IsolationDevRuntime.verifyAfterSkyforge(chunk, isolationProof);
        SkyforgeRuntimePerformanceMetrics.recordSince("terrain.realize", performanceStart);
        return Optional.of(result);
    }

    /**
     * Services ADMITTED deferred terrain only in chunks already available to the current generation
     * region. {@link WorldGenRegion#hasChunk(int, int)} is checked before every lookup, so this path
     * does not create generation tickets or force future chunks to exist.
     *
     * <p>Each successful exact terrain catch-up is immediately followed by that volume's normal
     * native population coordinator. The coordinator remains the replay/idempotence authority.
     */
    static int serviceAvailableCatchup(
            WorldGenLevel level,
            ChunkGenerator generator) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(generator, "generator");
        RuntimeBinding binding = ACTIVE.get();
        if (binding == null || !SkyforgePhysicalVolumeAdmissionStage.active()) {
            return 0;
        }
        if (!(level instanceof WorldGenRegion region)) {
            return 0;
        }

        int completed = 0;
        for (long chunkKey : SkyforgePhysicalVolumeAdmissionStage.eligibleCatchupChunkKeys()) {
            int chunkX = ChunkPos.getX(chunkKey);
            int chunkZ = ChunkPos.getZ(chunkKey);
            if (!region.hasChunk(chunkX, chunkZ)) {
                continue;
            }
            ChunkAccess target = region.getChunk(chunkX, chunkZ);
            for (var pending : SkyforgePhysicalVolumeAdmissionStage.eligibleCatchup(target.getPos())) {
                if (!realizeDeferred(binding, target, pending)) {
                    continue;
                }
                SkyforgeNativeSurfacePopulationStage.populateVolume(
                        level,
                        target,
                        generator,
                        pending.volumeId());
                completed++;
            }
        }
        return completed;
    }

    /** Services eligible exact-volume terrain records for one already-available chunk. */
    static int serviceCatchup(ChunkAccess chunk) {
        Objects.requireNonNull(chunk, "chunk");
        RuntimeBinding binding = ACTIVE.get();
        if (binding == null) {
            return 0;
        }
        int completed = 0;
        for (var pending : SkyforgePhysicalVolumeAdmissionStage.eligibleCatchup(chunk.getPos())) {
            if (realizeDeferred(binding, chunk, pending)) {
                completed++;
            }
        }
        return completed;
    }

    /**
     * Advances one bounded persisted deferred-terrain packet for the canonical obligation.
     *
     * <p>The eligible list is refreshed from the same admission-stage iteration used by
     * {@link #serviceCatchup(ChunkAccess)}. Repeated calls preserve exact-volume iteration order
     * while allowing the outer elapsed-time guard to yield between preparation/write quanta.
     */
    static DeferredCatchupPacketResult serviceOneCatchupPacket(
            ServerLevel level,
            ChunkAccess chunk,
            int maximumAssignedSolidWrites) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(chunk, "chunk");
        if (maximumAssignedSolidWrites <= 0) {
            throw new IllegalArgumentException("maximumAssignedSolidWrites must be positive");
        }
        RuntimeBinding binding = ACTIVE.get();
        if (binding == null) {
            return new DeferredCatchupPacketResult(false, false, 0, Optional.empty());
        }
        var progressData = SkyforgeDeferredTerrainWriteProgressData.get(level);
        for (var pending : SkyforgePhysicalVolumeAdmissionStage.eligibleCatchup(chunk.getPos())) {
            return realizeDeferredPacket(binding, chunk, pending, progressData, maximumAssignedSolidWrites);
        }
        return new DeferredCatchupPacketResult(false, false, 0, Optional.empty());
    }

    private static DeferredCatchupPacketResult realizeDeferredPacket(
            RuntimeBinding binding,
            ChunkAccess chunk,
            SkyforgePhysicalVolumeAdmissionStage.PendingRealization pending,
            SkyforgeDeferredTerrainWriteProgressData progressData,
            int maximumAssignedSolidWrites) {
        long performanceStart = SkyforgeRuntimePerformanceMetrics.start();
        WorldBounds volumeBounds = binding.adapter().volumeBounds(pending.volumeId())
                .orElseThrow(() -> new IllegalStateException(
                        "deferred realization requires exact bound volume " + pending.volumeId().path()));
        VerticalRange range = boundedVerticalRange(chunk, volumeBounds);
        if (range.height() <= 0) {
            throw new IllegalStateException(
                    "deferred exact-volume realization has no vertical overlap with target chunk");
        }

        var existing = progressData.find(pending.volumeId(), pending.chunkKey());
        MinecraftChunkMaterialization materialization = progressData
                .cachedMaterialization(pending.volumeId(), pending.chunkKey())
                .orElse(null);
        boolean rematerialized = materialization == null;
        if (rematerialized) {
            long materializeSliceStart = SkyforgeRuntimePerformanceMetrics.start();
            var preparation = progressData.getOrCreatePreparation(
                    pending.volumeId(),
                    chunk.getPos(),
                    range.minimumY(),
                    range.height());
            if (preparation.nextColumn() == 0) {
                SkyforgeRuntimePerformanceMetrics.recordSample(
                        "terrain.deferredVerticalSamples",
                        range.height());
            }

            var preparationAdvance = preparation.advance(
                    binding.adapter()::materializeExactColumns,
                    MAX_DEFERRED_MATERIALIZATION_COLUMNS_PER_QUANTUM);
            long materializeSliceNanos = SkyforgeRuntimePerformanceMetrics.elapsedSince(materializeSliceStart);
            preparation.recordWorkNanos(materializeSliceNanos);
            SkyforgeRuntimePerformanceMetrics.recordElapsed(
                    "terrain.deferred.materializeSlice",
                    materializeSliceNanos);
            SkyforgeRuntimePerformanceMetrics.recordDistributionSample(
                    "terrain.deferred.materializeSliceWallNanos",
                    materializeSliceNanos);
            SkyforgeRuntimePerformanceMetrics.recordDistributionSample(
                    "terrain.deferred.materializeSliceColumns",
                    preparationAdvance.preparedColumns());

            if (!preparationAdvance.complete()) {
                long quantumElapsedNanos = SkyforgeRuntimePerformanceMetrics.elapsedSince(performanceStart);
                SkyforgeRuntimePerformanceMetrics.recordElapsed(
                        "terrain.realizeDeferredPacket",
                        quantumElapsedNanos);
                SkyforgeRuntimePerformanceMetrics.recordDistributionSample(
                        "terrain.deferred.quantumWallNanos",
                        quantumElapsedNanos);
                return new DeferredCatchupPacketResult(true, false, 0, Optional.of(pending.volumeId()));
            }

            materialization = preparationAdvance.completedMaterialization().orElseThrow();
            SkyforgeRuntimePerformanceMetrics.recordElapsed(
                    "terrain.deferred.materialize",
                    preparation.cumulativeWorkNanos());
            progressData.discardCachedPreparation(pending.volumeId(), pending.chunkKey());

            Map<Long, SkyIslandWorldVolumeId> providerWriteClaims = Map.of();
            if (binding.nativeSurfaceTopAdapter().isPresent()) {
                MinecraftNativeSurfaceSnapshot snapshot = pending.nativeSurfaceSnapshot()
                        .orElseThrow(() -> new IllegalStateException(
                                "native-surface-adapted deferred realization lost its pre-decoration snapshot"));
                long adaptStart = SkyforgeRuntimePerformanceMetrics.start();
                var profile = binding.nativeSurfaceTopAdapter().orElseThrow().adaptTerrainProfile(
                        snapshot, materialization, binding.adapter());
                materialization = profile.materialization();
                providerWriteClaims = profile.providerWriteClaims();
                SkyforgeRuntimePerformanceMetrics.recordSince("terrain.deferred.adaptSurface", adaptStart);
            }
            progressData.cacheMaterialization(
                    pending.volumeId(), pending.chunkKey(), materialization, providerWriteClaims);
        }
        Map<Long, SkyIslandWorldVolumeId> providerWriteClaims =
                progressData.cachedProviderWriteClaims(pending.volumeId(), pending.chunkKey());

        int expectedSolidBlocks;
        if (existing.isPresent()) {
            expectedSolidBlocks = existing.orElseThrow().expectedSolidBlocks();
            if (rematerialized) {
                long solidCountStart = SkyforgeRuntimePerformanceMetrics.start();
                int reproducedSolidBlocks = materialization.solidBlockCount();
                SkyforgeRuntimePerformanceMetrics.recordSince("terrain.deferred.solidCount", solidCountStart);
                if (reproducedSolidBlocks != expectedSolidBlocks) {
                    throw new IllegalStateException(
                            "deferred terrain materialization changed across persisted resume");
                }
            }
        } else {
            long solidCountStart = SkyforgeRuntimePerformanceMetrics.start();
            expectedSolidBlocks = materialization.solidBlockCount();
            SkyforgeRuntimePerformanceMetrics.recordSince("terrain.deferred.solidCount", solidCountStart);
            SkyforgeRuntimePerformanceMetrics.recordDistributionSample(
                    "terrain.deferred.expectedSolidBlocks", expectedSolidBlocks);
        }
        var progress = progressData.getOrCreate(pending.volumeId(), pending.chunkKey(), expectedSolidBlocks);
        if (progress.terminal()) {
            progressData.discardCachedPreparation(pending.volumeId(), pending.chunkKey());
            progressData.discardCachedMaterialization(pending.volumeId(), pending.chunkKey());
            SkyforgePhysicalVolumeAdmissionStage.completeCatchup(pending);
            applyHydrology(chunk, binding);
            long quantumElapsedNanos = SkyforgeRuntimePerformanceMetrics.elapsedSince(performanceStart);
            SkyforgeRuntimePerformanceMetrics.recordElapsed("terrain.realizeDeferredPacket", quantumElapsedNanos);
            SkyforgeRuntimePerformanceMetrics.recordDistributionSample(
                    "terrain.deferred.quantumWallNanos", quantumElapsedNanos);
            return new DeferredCatchupPacketResult(true, true, 0, Optional.of(pending.volumeId()));
        }

        boolean exactAdmissionFastPath = SkyforgePhysicalVolumeAdmissionStage.canUseExactDeferredWriteFastPath(
                pending, chunk, range.minimumY(), range.height());
        SkyforgeRuntimePerformanceMetrics.recordSample(
                "terrain.deferredExactAdmissionFastPath", exactAdmissionFastPath ? 1L : 0L);
        long writeStart = SkyforgeRuntimePerformanceMetrics.start();
        var advance = binding.writer().writeDeferredSolidOverlayPacket(
                chunk,
                materialization,
                progress.cursor(),
                maximumAssignedSolidWrites,
                !exactAdmissionFastPath,
                providerWriteClaims);
        long writeElapsedNanos = SkyforgeRuntimePerformanceMetrics.elapsedSince(writeStart);
        SkyforgeRuntimePerformanceMetrics.recordElapsed("terrain.deferred.writePacket", writeElapsedNanos);
        SkyforgeRuntimePerformanceMetrics.recordDistributionSample(
                "terrain.deferred.packetWallNanos", writeElapsedNanos);
        SkyforgeRuntimePerformanceMetrics.recordDistributionSample(
                "terrain.deferred.packetAssignedSolidWrites", advance.assignedSolidWrites());

        if (advance.complete()
                && advance.cursor().cumulativeAssignedSolidWrites() != expectedSolidBlocks) {
            throw new IllegalStateException(
                    "completed deferred terrain packet count differs from authoritative solid count");
        }
        boolean terminal = advance.complete();
        progressData.store(progress.advance(advance, terminal));
        if (terminal) {
            long completeStart = SkyforgeRuntimePerformanceMetrics.start();
            SkyforgePhysicalVolumeAdmissionStage.completeCatchup(pending);
            applyHydrology(chunk, binding);
            progressData.discardCachedPreparation(pending.volumeId(), pending.chunkKey());
            progressData.discardCachedMaterialization(pending.volumeId(), pending.chunkKey());
            SkyforgeRuntimePerformanceMetrics.recordSince("terrain.deferred.completeCatchup", completeStart);
        }
        long quantumElapsedNanos = SkyforgeRuntimePerformanceMetrics.elapsedSince(performanceStart);
        SkyforgeRuntimePerformanceMetrics.recordElapsed("terrain.realizeDeferredPacket", quantumElapsedNanos);
        SkyforgeRuntimePerformanceMetrics.recordDistributionSample(
                "terrain.deferred.quantumWallNanos", quantumElapsedNanos);
        boolean worked = terminal || advance.assignedSolidWrites() > 0;
        return new DeferredCatchupPacketResult(worked, terminal, advance.assignedSolidWrites(), Optional.of(pending.volumeId()));
    }

    record DeferredCatchupPacketResult(
            boolean worked,
            boolean completed,
            int assignedSolidWrites,
            Optional<SkyIslandWorldVolumeId> servicedVolumeId) {
        DeferredCatchupPacketResult {
            Objects.requireNonNull(servicedVolumeId, "servicedVolumeId");
            if (assignedSolidWrites < 0) {
                throw new IllegalArgumentException("assignedSolidWrites must be nonnegative");
            }
            if (completed && !worked) {
                throw new IllegalArgumentException("completed packet must count as worked");
            }
            if (worked != servicedVolumeId.isPresent()) {
                throw new IllegalArgumentException("worked packet must identify exactly one serviced volume");
            }
        }
    }

    static int serviceOneCatchup(ChunkAccess chunk) {
        Objects.requireNonNull(chunk, "chunk");
        RuntimeBinding binding = ACTIVE.get();
        if (binding == null) {
            return 0;
        }
        for (var pending : SkyforgePhysicalVolumeAdmissionStage.eligibleCatchup(chunk.getPos())) {
            if (realizeDeferred(binding, chunk, pending)) {
                return 1;
            }
        }
        return 0;
    }

    private static boolean realizeDeferred(
            RuntimeBinding binding,
            ChunkAccess chunk,
            SkyforgePhysicalVolumeAdmissionStage.PendingRealization pending) {
        long performanceStart = SkyforgeRuntimePerformanceMetrics.start();
        WorldBounds volumeBounds = binding.adapter().volumeBounds(pending.volumeId())
                .orElseThrow(() -> new IllegalStateException(
                        "deferred realization requires exact bound volume " + pending.volumeId().path()));
        VerticalRange range = boundedVerticalRange(chunk, volumeBounds);
        if (range.height() <= 0) {
            throw new IllegalStateException(
                    "deferred exact-volume realization has no vertical overlap with target chunk");
        }
        SkyforgeRuntimePerformanceMetrics.recordSample(
                "terrain.deferredVerticalSamples",
                range.height());
        long materializeStart = SkyforgeRuntimePerformanceMetrics.start();
        MinecraftChunkMaterialization materialization = binding.adapter().materialize(
                pending.volumeId(),
                chunk.getPos(),
                range.minimumY(),
                range.height());
        SkyforgeRuntimePerformanceMetrics.recordSince(
                "terrain.deferred.materialize",
                materializeStart);
        Map<Long, SkyIslandWorldVolumeId> providerWriteClaims = Map.of();
        if (binding.nativeSurfaceTopAdapter().isPresent()) {
            MinecraftNativeSurfaceSnapshot snapshot = pending.nativeSurfaceSnapshot()
                    .orElseThrow(() -> new IllegalStateException(
                            "native-surface-adapted deferred realization lost its pre-decoration snapshot"));
            long adaptStart = SkyforgeRuntimePerformanceMetrics.start();
            var profile = binding.nativeSurfaceTopAdapter().orElseThrow().adaptTerrainProfile(
                    snapshot, materialization, binding.adapter());
            materialization = profile.materialization();
            providerWriteClaims = profile.providerWriteClaims();
            SkyforgeRuntimePerformanceMetrics.recordSince(
                    "terrain.deferred.adaptSurface",
                    adaptStart);
        }

        boolean exactAdmissionFastPath =
                SkyforgePhysicalVolumeAdmissionStage.canUseExactDeferredWriteFastPath(
                        pending,
                        chunk,
                        range.minimumY(),
                        range.height());
        SkyforgeRuntimePerformanceMetrics.recordSample(
                "terrain.deferredExactAdmissionFastPath",
                exactAdmissionFastPath ? 1L : 0L);

        int expectedSolidBlocks = -1;
        if (!exactAdmissionFastPath) {
            long solidCountStart = SkyforgeRuntimePerformanceMetrics.start();
            expectedSolidBlocks = materialization.solidBlockCount();
            SkyforgeRuntimePerformanceMetrics.recordSince(
                    "terrain.deferred.solidCount",
                    solidCountStart);
        }

        long writeStart = SkyforgeRuntimePerformanceMetrics.start();
        MinecraftChunkWriteResult result = exactAdmissionFastPath && providerWriteClaims.isEmpty()
                ? binding.writer().writeAdmittedExactSolidOverlay(chunk, materialization)
                : binding.writer().writeProviderTerrainOverlay(chunk, materialization, providerWriteClaims);
        SkyforgeRuntimePerformanceMetrics.recordSince(
                "terrain.deferred.write",
                writeStart);
        if (!exactAdmissionFastPath && result.solidBlockCount() != expectedSolidBlocks) {
            // Another exact volume still owns at least one blocked coordinate. Keep the record
            // pending until all owners have terminal admission decisions.
            return false;
        }
        long completeStart = SkyforgeRuntimePerformanceMetrics.start();
        SkyforgePhysicalVolumeAdmissionStage.completeCatchup(pending);
        applyHydrology(chunk, binding);
        SkyforgeRuntimePerformanceMetrics.recordSince(
                "terrain.deferred.completeCatchup",
                completeStart);
        SkyforgeRuntimePerformanceMetrics.recordSince("terrain.realizeDeferred", performanceStart);
        return true;
    }

    static Optional<MinecraftChunkMaterialization> materializeOccupancy(ChunkAccess chunk) {
        Objects.requireNonNull(chunk, "chunk");
        RuntimeBinding binding = ACTIVE.get();
        if (binding == null) {
            return Optional.empty();
        }
        return Optional.of(materialize(binding, chunk));
    }

    /** Backward-compatible scalar view of the richer composite early-height query. */
    static OptionalInt queryBaseHeight(
            int worldX,
            int worldZ,
            Heightmap.Types type,
            int minimumY,
            int height) {
        Optional<MinecraftSkyforgeHeightClaim> claim = queryBaseHeightClaim(
                worldX, worldZ, type, minimumY, height);
        return claim.isPresent() ? OptionalInt.of(claim.orElseThrow().height()) : OptionalInt.empty();
    }

    /**
     * Queries the alpha's fixed origin spawn column across admitted Skyforge volumes.
     *
     * <p>Only the explicit void-base generator calls this path. Ordinary base-world height queries
     * remain isolated from Skyforge terrain.
     */
    static OptionalInt querySpawnHeight(int minimumY, int height) {
        return queryBaseHeight(
                0,
                0,
                Heightmap.Types.WORLD_SURFACE_WG,
                minimumY,
                height);
    }

    /**
     * Legacy composite early-height query retained for diagnostics and compatibility tests.
     *
     * <p>Ordinary base-world generation must not call this under SF-IMP-0052. Island-owned
     * generation uses the exact-volume overload below.
     */
    static Optional<MinecraftSkyforgeHeightClaim> queryBaseHeightClaim(
            int worldX,
            int worldZ,
            Heightmap.Types type,
            int minimumY,
            int height) {
        Objects.requireNonNull(type, "type");
        if (height <= 0) {
            throw new IllegalArgumentException("height must be positive");
        }

        RuntimeBinding binding = ACTIVE.get();
        if (binding == null) {
            return Optional.empty();
        }

        ChunkPos chunkPos = new ChunkPos(Math.floorDiv(worldX, 16), Math.floorDiv(worldZ, 16));
        MinecraftChunkMaterialization materialization = binding.adapter().materialize(
                chunkPos,
                minimumY,
                height);
        int localX = worldX - chunkPos.getMinBlockX();
        int localZ = worldZ - chunkPos.getMinBlockZ();
        int maximumYExclusive = Math.addExact(minimumY, height);

        for (int worldY = maximumYExclusive - 1; worldY >= minimumY; worldY--) {
            var key = materialization.blockKeyAt(localX, worldY, localZ);
            var state = binding.writer().resolveForQuery(key);
            if (type.isOpaque().test(state)) {
                var volumeIds = binding.adapter().claimingVolumeIds(worldX, worldY, worldZ);
                if (volumeIds.isEmpty()) {
                    throw new IllegalStateException("materialized Skyforge height has no owning world volume");
                }
                return Optional.of(new MinecraftSkyforgeHeightClaim(worldY + 1, volumeIds));
            }
        }
        return Optional.empty();
    }

    /**
     * Evaluates one exact independently compiled island as an early height query.
     *
     * <p>Vanilla terrain and other stacked islands are intentionally invisible. An empty island
     * column remains empty rather than falling through to a different terrain owner.
     */
    static Optional<MinecraftSkyforgeHeightClaim> queryBaseHeightClaim(
            SkyIslandWorldVolumeId volumeId,
            int worldX,
            int worldZ,
            Heightmap.Types type,
            int minimumY,
            int height) {
        Objects.requireNonNull(volumeId, "volumeId");
        Objects.requireNonNull(type, "type");
        RuntimeBinding binding = ACTIVE.get();
        if (binding == null) {
            return Optional.empty();
        }
        OptionalInt firstFree = binding.adapter().firstFreeHeight(volumeId, worldX, worldZ, minimumY, height);
        return firstFree.isPresent()
                ? Optional.of(new MinecraftSkyforgeHeightClaim(firstFree.getAsInt(), List.of(volumeId)))
                : Optional.empty();
    }

    /** Returns the backend-neutral bounds of one exact runtime-bound island volume. */
    static Optional<WorldBounds> volumeBounds(SkyIslandWorldVolumeId volumeId) {
        Objects.requireNonNull(volumeId, "volumeId");
        RuntimeBinding binding = ACTIVE.get();
        return binding == null ? Optional.empty() : binding.adapter().volumeBounds(volumeId);
    }

    /**
     * Returns the exact discrete solid interval for one runtime-bound island column.
     *
     * <p>The interval comes from the accepted compiled support bridge and is therefore suitable for
     * physical-admission scans that need occupancy, not terrain-role classification.
     */
    static java.util.function.Supplier<SkyforgeClusterWaterForecast.Edge> waterEdge(SkyIslandWorldVolumeId owner, ChunkPos chunk) {
        var binding = ACTIVE.get();
        var adapter = binding.adapter();
        var surface = binding.nativeSurfaceTopAdapter().orElseThrow();
        return () -> surface.waterEdge(adapter, owner, chunk);
    }

    static SkyforgeNeoForge1211ChunkAdapter activeAdapter() { return ACTIVE.get().adapter(); }

    static Optional<SkyforgeExactVoxelSupportBounds.ColumnRange> integerSolidRange(
            SkyIslandWorldVolumeId volumeId,
            int worldX,
            int worldZ) {
        Objects.requireNonNull(volumeId, "volumeId");
        RuntimeBinding binding = ACTIVE.get();
        if (binding == null) {
            throw new IllegalStateException(
                    "exact column support requires an active Skyforge terrain binding");
        }
        return binding.adapter().integerSolidRange(volumeId, worldX, worldZ);
    }

    static Optional<List<SurfaceSupportAssessment>> assessSurfaceSupport(SurfaceSupportRequirements requirements) {
        Objects.requireNonNull(requirements, "requirements");
        RuntimeBinding binding = ACTIVE.get();
        return binding == null
                ? Optional.empty()
                : Optional.of(binding.adapter().assessSurfaceSupport(requirements));
    }

    static Optional<List<SurfaceFoundationAssessment>> assessSurfaceFoundation(
            SurfaceFoundationRequirements requirements) {
        Objects.requireNonNull(requirements, "requirements");
        RuntimeBinding binding = ACTIVE.get();
        return binding == null
                ? Optional.empty()
                : Optional.of(binding.adapter().assessSurfaceFoundation(requirements));
    }

    static Optional<TerrainBoxObservation> observeTerrainBox(
            SkyIslandWorldVolumeId volumeId,
            TerrainBoxObservationRequirements requirements) {
        Objects.requireNonNull(volumeId, "volumeId");
        Objects.requireNonNull(requirements, "requirements");
        RuntimeBinding binding = ACTIVE.get();
        return binding == null
                ? Optional.empty()
                : Optional.of(binding.adapter().observeTerrainBox(volumeId, requirements));
    }

    static Optional<Boolean> isSolidOwnedBy(
            SkyIslandWorldVolumeId volumeId,
            int worldX,
            int worldY,
            int worldZ) {
        Objects.requireNonNull(volumeId, "volumeId");
        RuntimeBinding binding = ACTIVE.get();
        return binding == null
                ? Optional.empty()
                : Optional.of(binding.adapter().isSolidOwnedBy(volumeId, worldX, worldY, worldZ));
    }

    static Optional<Boolean> isSolidOwnedByOtherVolume(
            SkyIslandWorldVolumeId volumeId,
            int worldX,
            int worldY,
            int worldZ) {
        Objects.requireNonNull(volumeId, "volumeId");
        RuntimeBinding binding = ACTIVE.get();
        return binding == null
                ? Optional.empty()
                : Optional.of(binding.adapter().isSolidOwnedByOtherVolume(
                        volumeId,
                        worldX,
                        worldY,
                        worldZ));
    }

    /** Compatibility binding for legacy hydrology fixtures and explicit rollback runs. */
    static AutoCloseable install(
            SkyforgeNeoForge1211ChunkAdapter adapter,
            SkyforgeNeoForge1211ChunkWriter writer) {
        return install(
                adapter,
                writer,
                Optional.empty(),
                Map.of(),
                HydrologyMode.LEGACY_COMPATIBILITY);
    }

    /** Convenience binding for one exact F4H-authorized volume. */
    static AutoCloseable installAuthorizedHydrology(
            SkyforgeNeoForge1211ChunkAdapter adapter,
            SkyforgeNeoForge1211ChunkWriter writer,
            SkyIslandHydrologyRuntimeAuthorization authorization) {
        Objects.requireNonNull(authorization, "authorization");
        return installQualifiedHydrology(
                adapter,
                writer,
                Map.of(authorization.association().realizedVolumeId(), authorization));
    }

    /**
     * Installs a qualified-only binding. Missing authorizations remain inert; they never fall back
     * to the legacy coarse planner.
     */
    static AutoCloseable installQualifiedHydrology(
            SkyforgeNeoForge1211ChunkAdapter adapter,
            SkyforgeNeoForge1211ChunkWriter writer,
            Map<SkyIslandWorldVolumeId, SkyIslandHydrologyRuntimeAuthorization> authorizations) {
        return install(
                adapter,
                writer,
                Optional.empty(),
                Objects.requireNonNull(authorizations, "authorizations"),
                HydrologyMode.QUALIFIED_ONLY);
    }

    static AutoCloseable installNativeSurfaceAdapted(
            SkyforgeNeoForge1211ChunkAdapter adapter,
            SkyforgeNeoForge1211ChunkWriter writer) {
        return install(
                adapter,
                writer,
                Optional.of(new MinecraftNativeSurfaceTopAdapter()),
                Map.of(),
                HydrologyMode.LEGACY_COMPATIBILITY);
    }

    private static synchronized AutoCloseable install(
            SkyforgeNeoForge1211ChunkAdapter adapter,
            SkyforgeNeoForge1211ChunkWriter writer,
            Optional<MinecraftNativeSurfaceTopAdapter> nativeSurfaceTopAdapter,
            Map<SkyIslandWorldVolumeId, SkyIslandHydrologyRuntimeAuthorization> hydrologyAuthorizations,
            HydrologyMode hydrologyMode) {
        if (READ_ONLY_HYDROLOGY.get() != null) {
            throw new IllegalStateException("a read-only hydrology fence is already installed");
        }
        RuntimeBinding binding = new RuntimeBinding(
                adapter, writer, nativeSurfaceTopAdapter, hydrologyAuthorizations, hydrologyMode, null,
                Boolean.getBoolean(SkyforgeNeoForge1211DevRuntime.ALPHA_CLUSTER_REVIEW_PROPERTY)
                        && nativeSurfaceTopAdapter.isPresent() ? new java.util.concurrent.ConcurrentHashMap<>() : null);
        if (!ACTIVE.compareAndSet(null, binding)) {
            throw new IllegalStateException("a Skyforge post-surface runtime binding is already installed");
        }
        return () -> {
            if (!ACTIVE.compareAndSet(binding, null)) {
                throw new IllegalStateException("Skyforge post-surface runtime binding changed before close");
            }
        };
    }


    /**
     * Restores only the exact static-water tick mask from an already validated authorization.
     * Does not install terrain generation, a writer, removal authority, or native adaptation.
     */
    static synchronized AutoCloseable installReadOnlyHydrologyFence(
            SkyIslandHydrologyRuntimeAuthorization authorization) {
        Objects.requireNonNull(authorization, "authorization");
        if (ACTIVE.get() != null) {
            throw new IllegalStateException("cannot install a read-only fence over a terrain binding");
        }
        var positions = SkyforgeAuthoredVisibleHydrologyAdapter.authorizedWaterPositions(authorization);
        if (positions.isEmpty()) {
            throw new IllegalArgumentException("read-only hydrology fence requires qualified water positions");
        }
        if (!READ_ONLY_HYDROLOGY.compareAndSet(null, positions)) {
            throw new IllegalStateException("a read-only hydrology fence is already installed");
        }
        return () -> {
            if (!READ_ONLY_HYDROLOGY.compareAndSet(positions, null)) {
                throw new IllegalStateException("read-only hydrology fence changed before close");
            }
        };
    }

    static boolean hasReadOnlyHydrologyFence() {
        return READ_ONLY_HYDROLOGY.get() != null;
    }


    /** Read-only prepared-world water is scoped to the Overworld, not unrelated dimensions. */
    static boolean isAuthoredVisibleHydrologyPosition(
            net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension,
            BlockPos position) {
        Objects.requireNonNull(dimension, "dimension");
        if (!dimension.equals(net.minecraft.world.level.Level.OVERWORLD)) {
            return false;
        }
        return isAuthoredVisibleHydrologyPosition(position);
    }

    static boolean isAuthoredVisibleHydrologyPosition(BlockPos position) {
        Objects.requireNonNull(position, "position");
        RuntimeBinding binding = ACTIVE.get();
        if (binding == null) {
            var positions = READ_ONLY_HYDROLOGY.get();
            return positions != null && positions.contains(position.asLong());
        }
        if (binding.hydrologyMode() == HydrologyMode.QUALIFIED_ONLY) {
            return binding.qualifiedHydrologyBinding().authorizedWaterPositions().values().stream()
                    .anyMatch(positions -> positions.contains(position.asLong()));
        }
        return binding.adapter().isAuthoredVisibleHydrologyPosition(position);
    }

    static boolean hasActiveBinding() {
        return ACTIVE.get() != null;
    }

    static boolean hasNativeSurfaceAdaptation() {
        RuntimeBinding binding = ACTIVE.get();
        return binding != null && binding.nativeSurfaceTopAdapter().isPresent();
    }

    /** Candidate exact Skyforge volumes whose provider snapshots may shape this chunk. */
    static java.util.List<io.github.nidaba.skyforge.world.SkyIslandWorldVolume> candidateVolumesForSnapshot(
            ChunkAccess chunk) {
        Objects.requireNonNull(chunk, "chunk");
        RuntimeBinding binding = ACTIVE.get();
        return binding == null ? java.util.List.of() : binding.adapter().candidateVolumes(chunk);
    }

    /** Cheap catalog prefilter used before snapshot capture or full terrain projection. */
    static boolean hasCandidateVolume(ChunkAccess chunk) {
        Objects.requireNonNull(chunk, "chunk");
        RuntimeBinding binding = ACTIVE.get();
        if (binding == null) {
            return false;
        }
        long performanceStart = SkyforgeRuntimePerformanceMetrics.start();
        boolean candidate = binding.adapter().hasCandidateVolume(
                chunk.getPos(),
                chunk.getMinBuildHeight(),
                chunk.getHeight());
        if (!candidate) {
            SkyforgeRuntimePerformanceMetrics.recordSince(
                    "terrain.noCandidatePrefilter",
                    performanceStart);
        }
        return candidate;
    }

    /**
     * Requires the explicit runtime-bound volume to intersect the native target chunk.
     *
     * <p>Stacked X/Z candidates are valid because the caller already owns an exact generation-domain
     * identity and structure placement is fenced to that same exact volume. This guard therefore
     * validates membership only; it never infers an owner from horizontal position.
     */
    static void requireCandidateVolume(
            SkyIslandWorldVolumeId volumeId,
            ChunkAccess chunk) {
        Objects.requireNonNull(volumeId, "volumeId");
        Objects.requireNonNull(chunk, "chunk");
        RuntimeBinding binding = ACTIVE.get();
        if (binding == null) {
            throw new IllegalStateException("native structure lifecycle requires an active Skyforge runtime binding");
        }
        boolean candidate = binding.adapter().candidateVolumes(chunk).stream()
                .anyMatch(volume -> volume.id().equals(volumeId));
        if (!candidate) {
            throw new IllegalStateException(
                    "native structure lifecycle requires its exact Skyforge volume to intersect the target chunk");
        }
    }

    /**
     * Intersects Minecraft's half-open build interval with Skyforge's conservative closed volume
     * bounds. The +1 conversion on the maximum Y retains the closed upper support sample exactly.
     */
    static VerticalRange boundedVerticalRange(ChunkAccess chunk, WorldBounds volumeBounds) {
        Objects.requireNonNull(chunk, "chunk");
        Objects.requireNonNull(volumeBounds, "volumeBounds");

        int chunkMinimumY = chunk.getMinBuildHeight();
        int chunkMaximumYExclusive = chunk.getMaxBuildHeight();
        int boundedMinimumY = Math.min(
                chunkMaximumYExclusive,
                Math.max(chunkMinimumY, floorToInt(volumeBounds.minimumY())));
        long volumeMaximumYExclusive = Math.addExact((long) floorToInt(volumeBounds.maximumY()), 1L);
        int boundedMaximumYExclusive = Math.max(
                chunkMinimumY,
                (int) Math.min((long) chunkMaximumYExclusive, volumeMaximumYExclusive));
        if (boundedMaximumYExclusive < boundedMinimumY) {
            boundedMaximumYExclusive = boundedMinimumY;
        }
        return new VerticalRange(boundedMinimumY, boundedMaximumYExclusive);
    }

    /**
     * Bounds direct chunk materialization to the union of exact candidate volumes. Provider-driven
     * top projection is the only operation allowed to extend above authored bounds, and its rise
     * cap is included explicitly. This keeps the materializer and writer from scanning empty
     * build-height ranges while preserving every authored voxel and every admissible provider lift.
     */
    private static VerticalRange boundedMaterializationRange(
            RuntimeBinding binding,
            ChunkAccess chunk,
            int providerRise) {
        if (providerRise < 0) {
            throw new IllegalArgumentException("providerRise must be nonnegative");
        }
        int minimumY = chunk.getMaxBuildHeight();
        int maximumYExclusive = chunk.getMinBuildHeight();
        for (var volume : binding.adapter().candidateVolumes(chunk)) {
            WorldBounds bounds = binding.adapter().volumeBounds(volume.id())
                    .orElseThrow(() -> new IllegalStateException(
                            "candidate terrain volume lost its runtime bounds"));
            VerticalRange authoredRange = boundedVerticalRange(chunk, bounds);
            minimumY = Math.min(minimumY, authoredRange.minimumY());
            long projectedMaximumExclusive = Math.addExact(
                    (long) floorToInt(bounds.maximumY()),
                    Math.addExact((long) providerRise, 1L));
            int boundedProjectedMaximumExclusive = (int) Math.min(
                    (long) chunk.getMaxBuildHeight(),
                    projectedMaximumExclusive);
            maximumYExclusive = Math.max(maximumYExclusive, boundedProjectedMaximumExclusive);
        }
        if (minimumY == chunk.getMaxBuildHeight()) {
            throw new IllegalStateException("candidate terrain chunk has no bounded materialization interval");
        }
        maximumYExclusive = Math.max(minimumY, maximumYExclusive);
        return new VerticalRange(minimumY, maximumYExclusive);
    }

    private static int floorToInt(double value) {
        double floored = Math.floor(value);
        if (floored < Integer.MIN_VALUE || floored > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("world bound exceeds Minecraft integer coordinates: " + value);
        }
        return (int) floored;
    }

    record VerticalRange(int minimumY, int maximumYExclusive) {
        VerticalRange {
            if (maximumYExclusive < minimumY) {
                throw new IllegalArgumentException("vertical range maximum must not precede minimum");
            }
        }

        int height() {
            return maximumYExclusive - minimumY;
        }
    }

    /**
     * Routes hydrology through the explicit F4H authorization when this binding has one.
     * Legacy bindings remain reachable for compatibility fixtures and rollback.
     */
    private static void applyHydrology(ChunkAccess chunk, RuntimeBinding binding) {
        Objects.requireNonNull(chunk, "chunk");
        Objects.requireNonNull(binding, "binding");
        if (binding.hydrologyMode() == HydrologyMode.QUALIFIED_ONLY) {
            SkyforgeAuthoredVisibleHydrologyAdapter.applyAvailable(
                    chunk, binding.adapter(), binding.qualifiedHydrologyBinding());
            return;
        }
        SkyforgeAuthoredVisibleHydrologyAdapter.applyAvailable(chunk, binding.adapter());
    }

    private static MinecraftChunkMaterialization materialize(RuntimeBinding binding, ChunkAccess chunk) {
        return binding.adapter().materialize(
                chunk.getPos(),
                chunk.getMinBuildHeight(),
                chunk.getHeight());
    }

    private enum HydrologyMode {
        LEGACY_COMPATIBILITY,
        QUALIFIED_ONLY
    }

    static void clearClusterGround() {
        var binding = ACTIVE.get();
        if (binding != null && binding.clusterGround() != null) binding.clusterGround().clear();
    }

    static Optional<SkyforgeClusterGround> clusterGround(ChunkPos pos) {
        var binding = ACTIVE.get();
        return binding == null || binding.clusterGround() == null
                ? Optional.empty() : Optional.ofNullable(binding.clusterGround().get(pos.toLong()));
    }

    static boolean releaseFinishedGround(long key, SkyIslandWorldVolumeId owner) {
        var binding = ACTIVE.get();
        if (binding == null || binding.clusterGround() == null) return false;
        var ground = binding.clusterGround().get(key);
        return ground != null && ground.belongsTo(owner) && binding.clusterGround().remove(key, ground);
    }

    private record RuntimeBinding(
            SkyforgeNeoForge1211ChunkAdapter adapter,
            SkyforgeNeoForge1211ChunkWriter writer,
            Optional<MinecraftNativeSurfaceTopAdapter> nativeSurfaceTopAdapter,
            Map<SkyIslandWorldVolumeId, SkyIslandHydrologyRuntimeAuthorization> hydrologyAuthorizations,
            HydrologyMode hydrologyMode,
            SkyforgeAuthoredVisibleHydrologyAdapter.QualifiedHydrologyBinding qualifiedHydrologyBinding,
            Map<Long, SkyforgeClusterGround> clusterGround) {
        private RuntimeBinding {
            Objects.requireNonNull(adapter, "adapter");
            Objects.requireNonNull(writer, "writer");
            Objects.requireNonNull(nativeSurfaceTopAdapter, "nativeSurfaceTopAdapter");
            hydrologyAuthorizations = Map.copyOf(
                    Objects.requireNonNull(hydrologyAuthorizations, "hydrologyAuthorizations"));
            Objects.requireNonNull(hydrologyMode, "hydrologyMode");
            for (var entry : hydrologyAuthorizations.entrySet()) {
                if (!entry.getKey().equals(entry.getValue().association().realizedVolumeId())) {
                    throw new IllegalArgumentException(
                            "runtime hydrology authorization key must match its exact realized volume id");
                }
                var catalogVolume = adapter.worldVolume(entry.getKey())
                        .orElseThrow(() -> new IllegalArgumentException(
                                "F4H authorization references a volume outside the exact runtime catalog"));
                if (!entry.getValue().association().realizedVolume().equals(catalogVolume)) {
                    throw new IllegalArgumentException(
                            "F4H authorization must match the exact catalog volume");
                }
            }
            if (hydrologyMode == HydrologyMode.LEGACY_COMPATIBILITY
                    && !hydrologyAuthorizations.isEmpty()) {
                throw new IllegalArgumentException(
                        "legacy compatibility binding cannot carry qualified hydrology authorizations");
            }
            if (hydrologyMode == HydrologyMode.QUALIFIED_ONLY) {
                qualifiedHydrologyBinding =
                        SkyforgeAuthoredVisibleHydrologyAdapter.bindQualified(hydrologyAuthorizations);
            } else if (qualifiedHydrologyBinding != null) {
                throw new IllegalArgumentException(
                        "legacy compatibility binding cannot carry a qualified hydrology projection");
            }
        }
    }
}
