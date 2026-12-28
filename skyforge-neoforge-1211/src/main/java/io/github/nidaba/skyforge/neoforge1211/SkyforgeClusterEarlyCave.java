package io.github.nidaba.skyforge.neoforge1211;

import io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId;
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
final class SkyforgeClusterEarlyCave {
    static boolean interior(int local) {
        return local >= SkyforgeClusterCave.SHELL && local < 16 - SkyforgeClusterCave.SHELL;
    }

    static void carve(ChunkAccess chunk, SkyforgeClusterGround ground, SkyIslandWorldVolumeId owner) {
        if (!(chunk instanceof ProtoChunk) || chunk instanceof ImposterProtoChunk || ground.caveSample == null) return;
        long start = System.nanoTime();
        var pos = chunk.getPos();
        int shift = SkyforgeClusterSummits.water(owner.groupOrdinal()) - ground.sourceWater;
        var candidates = new LinkedHashSet<BlockPos>();
        var checked = new HashMap<BlockPos, Boolean>();
        for (int i = 0; i < 256; i++) {
            if (!interior(i & 15) || !interior(i >> 4)) continue;
            SkyforgeClusterProviderPassage.collectVolume(ground.caveSample, pos, i, shift,
                    p -> ground.owns(owner, p) && SkyforgeClusterGeology.host(chunk.getBlockState(p))
                            && SkyforgeClusterCave.buffered(p, q -> checked.computeIfAbsent(q, key ->
                                    ground.owns(owner, key)
                                    && ground.originalTop(key.getX(), key.getZ()) - key.getY() >= 8
                                    && SkyforgeClusterGeology.host(chunk.getBlockState(key)))), candidates);
        }
        var networks = new SkyforgeClusterHubCaves.Networks();
        while (!candidates.isEmpty())
            networks.consider(SkyforgeClusterProviderPassage.take(candidates, Integer.MAX_VALUE));
        var original = new HashMap<BlockPos, BlockState>();
        for (var p : networks.select()) {
            original.put(p, chunk.getBlockState(p));
            chunk.setBlockState(p, Blocks.CAVE_AIR.defaultBlockState(), false);
        }
        ground.earlyAir = original;
        ground.earlyNanos = System.nanoTime() - start;
    }
}
