package io.github.nidaba.skyforge.neoforge1211;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Narrow public bridge used only by the isolated worldgen mixin package. */
public final class SkyforgeWorldGenRegionDomainBridge {
    private SkyforgeWorldGenRegionDomainBridge() {}

    public static boolean active() {
        return SkyforgePopulationExecutionStage.activeExecution().isPresent()
                || SkyforgeStructurePlacementExecutionStage.active();
    }

    /** True only while one exact-volume native population feature is executing. */
    public static boolean populationActive() {
        return SkyforgePopulationExecutionStage.activeExecution().isPresent();
    }

    /** Independent stream so nest ordering consumes no draws from the native tree. */
    public static void shuffleNestSites(java.util.List<BlockPos> sites) {
        if (!populationHeightVirtualizationActive() || !SkyforgeClusterSummits.hub() || sites.isEmpty()) {
            java.util.Collections.shuffle(sites);
            return;
        }
        long seed = SkyforgePopulationExecutionStage.activeExecution().orElseThrow().operation().seed();
        sites.sort(BlockPos::compareTo);
        java.util.Collections.shuffle(sites, new java.util.Random(seed ^ sites.getFirst().asLong()));
        SkyforgeRuntimePerformanceMetrics.recordSample("cluster.nestCandidates", sites.size());
    }

    /**
     * True only while the vegetal-decoration phase needs a deterministic direct-chunk height view.
     *
     * <p>The direct {@code ChunkAccess#getHeight} seam was introduced for native tree placement:
     * stable LevelChunk heightmaps can otherwise expose vegetation written by earlier scheduling.
     * Keep that extra virtualization scoped to the observed vegetation dependency so unrelated
     * population phases retain their previously accepted lifecycle/read behavior.
     */
    public static boolean populationHeightVirtualizationActive() {
        return SkyforgePopulationExecutionStage.activeExecution()
                .map(execution -> execution.operation().generationStep()
                        == net.minecraft.world.level.levelgen.GenerationStep.Decoration.VEGETAL_DECORATION.ordinal())
                .orElse(false);
    }

    /** Resolve leaf/log conflicts against physical storage, without changing virtual feature reads. */
    public static boolean protectsTrunk(net.minecraft.world.level.chunk.LevelChunk chunk,
            BlockPos pos, BlockState incoming) {
        if (incoming.is(net.minecraft.world.level.block.Blocks.TALL_GRASS)
                && populationHeightVirtualizationActive() && SkyforgeAlphaClusterCatalog.regionalPairEnabled()
                && !chunk.isOutsideBuildHeight(pos)) {
            SkyforgeNeoForge1211SurfaceStage.clusterGround(chunk.getPos())
                    .filter(g -> g.belongsTo(SkyforgePopulationExecutionStage.activeExecution().orElseThrow()
                            .operation().volumeId()))
                    .ifPresent(g -> g.grassWrites.add(pos.asLong()));
        }
        if (!populationHeightVirtualizationActive() || !incoming.is(net.minecraft.tags.BlockTags.LEAVES)
                || chunk.isOutsideBuildHeight(pos)) return false;
        var section = chunk.getSection(chunk.getSectionIndex(pos.getY()));
        var stored = section.getBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
        if (!stored.is(net.minecraft.tags.BlockTags.LOGS)) return false;
        SkyforgeRuntimePerformanceMetrics.recordSample("population.protectedTrunk", 1);
        if (SkyforgeAutomatedAcceptanceHarness.serverMode()) {
            SkyforgeNeoForge1211BiomePopulationDevRuntime.recordProtectedTrunk(pos);
        }
        return true;
    }

    public static boolean isVisible(BlockPos position) {
        Objects.requireNonNull(position, "position");
        if (!SkyforgeStructurePlacementExecutionStage.isVisible(position)) {
            return false;
        }
        return SkyforgePopulationExecutionStage.activeExecution()
                .map(execution -> execution.isVisible(position))
                .orElse(true);
    }

    /** Phase- and position-aware virtual block state for reads hidden from the active operation. */
    public static BlockState hiddenBlockState(BlockPos position) {
        Objects.requireNonNull(position, "position");
        return SkyforgePopulationExecutionStage.activeExecution()
                .map(execution -> execution.hiddenBlockState(position))
                .orElseGet(() -> net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
    }

    /**
     * Non-mutating preflight used by {@code WorldGenLevel.ensureCanWrite}.
     *
     * <p>Vanilla ore generation and other optimized features may acquire raw chunk sections and
     * write them directly after this preflight, bypassing Level/WorldGenRegion#setBlock. Therefore
     * exact-volume isolation must participate here as well as at the high-level write seam.
     */
    public static boolean canWrite(BlockPos position) {
        Objects.requireNonNull(position, "position");
        if (!SkyforgeStructurePlacementExecutionStage.canWrite(position)) {
            return false;
        }
        var execution = SkyforgePopulationExecutionStage.activeExecution();
        if (execution.isEmpty()) {
            return true;
        }
        var active = execution.orElseThrow();
        boolean accepted = active.canWrite(position);
        if (accepted && SkyforgeClusterOres.active(active.operation())) SkyforgeClusterGeologySync.candidate(position);
        SkyforgeUndergroundPlacementProbe.observeWritePreflight(
                active.operation(),
                position,
                accepted);
        return accepted;
    }

    public static boolean acceptWrite(BlockPos position) {
        Objects.requireNonNull(position, "position");
        if (!SkyforgeStructurePlacementExecutionStage.canWrite(position)) {
            return false;
        }
        var execution = SkyforgePopulationExecutionStage.activeExecution();
        if (execution.isEmpty()) {
            return true;
        }
        var active = execution.orElseThrow();
        boolean accepted = active.acceptWrite(position);
        SkyforgeUndergroundPlacementProbe.observeWriteDecision(
                active.operation(),
                position,
                accepted);
        return accepted;
    }

    /** State-aware write admission for high-level native feature writes. */
    public static boolean acceptWrite(BlockPos position, BlockState state) {
        Objects.requireNonNull(position, "position");
        Objects.requireNonNull(state, "state");
        if (!SkyforgeStructurePlacementExecutionStage.canWrite(position)) {
            return false;
        }
        var execution = SkyforgePopulationExecutionStage.activeExecution();
        if (execution.isEmpty()) {
            return true;
        }
        var active = execution.orElseThrow();
        boolean accepted = active.acceptWrite(position, state);
        SkyforgeUndergroundPlacementProbe.observeWriteDecision(
                active.operation(),
                position,
                accepted);
        return accepted;
    }

    public static OptionalInt exactHeight(
            Heightmap.Types heightmapType,
            int worldX,
            int worldZ,
            int minimumY,
            int height) {
        Objects.requireNonNull(heightmapType, "heightmapType");
        var execution = SkyforgePopulationExecutionStage.activeExecution();
        if (execution.isEmpty()) {
            return OptionalInt.empty();
        }
        var operation = execution.orElseThrow().operation();
        if ((worldX >> 4) == operation.originChunk().x && (worldZ >> 4) == operation.originChunk().z) {
            var ground = SkyforgePopulationExecutionStage.vegetationGround(operation);
            if (ground.isPresent()) {
                var y = ground.orElseThrow().firstFree(operation.volumeId(), worldX, worldZ, minimumY, height);
                SkyforgeRuntimePerformanceMetrics.recordSample("cluster.vegetationGroundQueries", 1);
                return OptionalInt.of(y.orElse(minimumY));
            }
        }
        var claim = SkyforgeNeoForge1211SurfaceStage.queryBaseHeightClaim(
                operation.volumeId(),
                worldX,
                worldZ,
                heightmapType,
                minimumY,
                height);
        return claim.isPresent()
                ? OptionalInt.of(claim.orElseThrow().height())
                : OptionalInt.of(minimumY);
    }

    /**
     * Returns the biome assigned to the active exact-volume population domain.
     *
     * <p>Use the center of the requested quart for position-aware surface fields.
     */
    public static Optional<Holder<Biome>> exactBiome(
            int quartX,
            int quartY,
            int quartZ) {
        return SkyforgePopulationExecutionStage.activeExecution()
                .flatMap(execution -> execution.domainBiome(
                        new BlockPos(quartX * 4 + 2, quartY * 4 + 2, quartZ * 4 + 2)));
    }

    /**
     * Returns the biome visible at a block position while an exact-volume population operation is
     * active.
     *
     * <p>Minecraft's ordinary {@code LevelReader#getBiome(BlockPos)} path delegates through
     * {@code BiomeManager#getBiome(BlockPos)}. That manager-level lookup does not necessarily call
     * back through {@code WorldGenRegion#getUncachedNoiseBiome} in a way a region mixin can safely
     * rely on. Exposing the same thread-local domain biome here lets the adapter scope the actual
     * biome-manager read seam without mutating base-world biome storage.
     */
    public static Optional<Holder<Biome>> exactBiome(BlockPos position) {
        Objects.requireNonNull(position, "position");
        return SkyforgePopulationExecutionStage.activeExecution()
                .flatMap(execution -> execution.domainBiome(position));
    }
}
