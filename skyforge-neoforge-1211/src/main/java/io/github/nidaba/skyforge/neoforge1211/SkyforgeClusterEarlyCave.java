package io.github.nidaba.skyforge.neoforge1211;

import java.util.HashMap;
import java.util.LinkedHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.ImposterProtoChunk;

/** Fresh server fixture only. A local connected subset meeting the normal minimum
 * cannot become too small when adjacent chunks add the rest of the component. */
public final class SkyforgeClusterEarlyCave {
    static boolean interior(int local) {
        return local >= SkyforgeClusterCave.SHELL && local < 16 - SkyforgeClusterCave.SHELL;
    }

    public static void beforeLight(net.minecraft.server.level.ServerLevel level, ChunkAccess chunk) {
        if (!SkyforgeAutomatedAcceptanceHarness.serverMode() || !SkyforgeAlphaClusterCatalog.regionalPairEnabled()
                || level != level.getServer().overworld() || !(chunk instanceof ProtoChunk)
                || chunk instanceof ImposterProtoChunk || chunk.getPersistedStatus()
                        .isOrAfter(net.minecraft.world.level.chunk.status.ChunkStatus.LIGHT)) return;
        var owner = SkyforgeNeoForge1211DevRuntime.catalog().volumes().get(7).id();
        if (!SkyforgeNeoForge1211BiomePopulationDevRuntime.earlyCaveFixture(owner)) return;
        var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(chunk.getPos()).orElse(null);
        if (ground == null || !ground.belongsTo(owner) || ground.caveSample == null || ground.earlyNanos != 0) return;
        long start = System.nanoTime();
        var pos = chunk.getPos();
        int shift = SkyforgeClusterSummits.water(owner.groupOrdinal()) - ground.sourceWater;
        var candidates = new LinkedHashSet<BlockPos>();
        // LIGHT requires INITIALIZE_LIGHT in the surrounding ring. Read only
        // pre-carve masks published at FEATURES, never a neighbor's live state.
        var ring = new SkyforgeClusterGround[9];
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            var neighbor = new net.minecraft.world.level.ChunkPos(pos.x + dx, pos.z + dz);
            ring[4 + dx + 3 * dz] = SkyforgeNeoForge1211SurfaceStage.clusterGround(neighbor)
                    .filter(g -> g.belongsTo(owner)).orElse(null);
        }
        java.util.function.Predicate<BlockPos> buried = p -> ground.owns(owner, p)
                && SkyforgeClusterGeology.host(chunk.getBlockState(p))
                && SkyforgeClusterCave.buffered(p, q -> {
                    var g = ring[4 + ((q.getX() >> 4) - pos.x) + 3 * ((q.getZ() >> 4) - pos.z)];
                    return g != null && g.buriedRock(q);
                });
        for (int i = 0; i < 256; i++)
            SkyforgeClusterProviderPassage.collectVolume(ground.caveSample, pos, i, shift, buried, candidates);
        var networks = new SkyforgeClusterHubCaves.Networks();
        while (!candidates.isEmpty())
            networks.consider(SkyforgeClusterProviderPassage.take(candidates, Integer.MAX_VALUE));
        var selected = networks.select();
        int runs = selected.size();
        // Carvers cut source rock, distinct from the provider's dry runs.
        // Only a proven local connection or a self-sufficient component
        // qualifies. The full survey independently replays all source cuts.
        var cuts = new LinkedHashSet<BlockPos>();
        SkyforgeClusterSourceCarvers.collect(ground.caveSample, pos, shift,
                p -> SkyforgeClusterSourceCarvers.outsideSpawn(p) && buried.test(p), cuts);
        SkyforgeClusterSourceCarvers.integrate(selected, cuts, null);
        var trial = SkyforgeNeoForge1211BiomePopulationDevRuntime.waterTrial();
        if (trial != null) trial.inspect(level, chunk, ground, selected);
        var original = new HashMap<BlockPos, BlockState>();
        for (var p : selected) {
            original.put(p, chunk.getBlockState(p));
            chunk.setBlockState(p, Blocks.CAVE_AIR.defaultBlockState(), false);
        }
        ground.earlyAir = original;
        ground.earlyCarvers = selected.size() - runs;
        ground.earlyNanos = System.nanoTime() - start;
    }
}
