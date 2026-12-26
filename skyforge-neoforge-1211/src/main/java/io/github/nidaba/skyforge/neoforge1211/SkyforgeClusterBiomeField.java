package io.github.nidaba.skyforge.neoforge1211;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

/** Sparse overrides to the owner land biome. A Minecraft palette cell spans
 * four blocks on each axis. Never grant a cave or river a whole column. */
final class SkyforgeClusterBiomeField {
    static final int LUSH = 8, DRIPSTONE = 16;
    private final Map<Long, ResourceKey<Biome>> overrides = new HashMap<>();

    static long cell(BlockPos p) {
        return BlockPos.asLong(p.getX() >> 2, p.getY() >> 2, p.getZ() >> 2);
    }

    ResourceKey<Biome> at(int x, int y, int z, ResourceKey<Biome> land) {
        return overrides.getOrDefault(BlockPos.asLong(x, y, z), land);
    }

    static ResourceKey<Biome> choose(int lush, int drip, int total) {
        if (total < 4) return null;
        if (lush * 2 > total) return Biomes.LUSH_CAVES;
        if (drip * 2 > total) return Biomes.DRIPSTONE_CAVES;
        return null;
    }

    // A daylight shaft can expose a much lower floor than the original top.
    // Resolve against the finished chunk before publishing a whole 4x4x4 cell.
    static boolean exposed(net.minecraft.world.level.chunk.LevelChunk chunk, int qx, int qy, int qz) {
        for (int x = qx * 4; x < qx * 4 + 4; x++) for (int z = qz * 4; z < qz * 4 + 4; z++) {
            int top = chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (((top + 1) >> 2) == qy && chunk.getBlockState(new BlockPos(x, top, z)).getFluidState().isEmpty())
                return true;
        }
        return false;
    }

    static Set<BlockPos> compile(Set<BlockPos> cave, Set<BlockPos> submerged, int datum) {
        var lush = new java.util.TreeSet<BlockPos>();
        var counts = new HashMap<Long, int[]>();
        for (var group : java.util.List.of(cave, submerged)) for (var p : group) {
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(p)).orElseThrow();
            if (ground.caveSample == null) continue;
            int mask = SkyforgeClusterCaveHabitat.lookup(ground.caveSample, p, datum - ground.sourceWater);
            var votes = counts.computeIfAbsent(cell(p), unused -> new int[3]);
            if ((mask & LUSH) != 0) votes[0]++;
            if ((mask & DRIPSTONE) != 0) votes[1]++;
            votes[2]++;
        }
        counts.forEach((key, votes) -> {
            var biome = choose(votes[0], votes[1], votes[2]);
            if (biome == null) return;
            var base = BlockPos.of(key).multiply(4);
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(base)).orElseThrow();
            if (!ground.buried(base)) return;
            ground.field.overrides.put(key, biome);
            if (biome.equals(Biomes.LUSH_CAVES)) lush.add(base);
        });
        return lush;
    }

    static void rivers(Set<Long> mask, Map<Long, Long> surfaces) {
        var counts = new HashMap<Long, Integer>();
        for (long packed : mask) {
            var p = BlockPos.of(packed);
            if (surfaces.containsKey(BlockPos.asLong(p.getX(), 0, p.getZ())))
                counts.merge(cell(p), 1, Integer::sum);
        }
        counts.forEach((key, count) -> {
            if (count < 32) return;
            var base = BlockPos.of(key).multiply(4);
            // Keep every shoreline quart with a dry land column in the land field.
            for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++)
                if (!mask.contains(base.offset(x, 0, z).asLong())) return;
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(base)).orElseThrow();
            ground.field.overrides.put(key, Biomes.RIVER);
        });
    }

    static void audit(ServerLevel level, String label, Set<BlockPos> air, Set<Long> water) {
        var metrics = new HashMap<String, Object>();
        String prefix = label + "Field";
        int lush = 0, drip = 0, river = 0;
        var caves = new SkyforgeClusterBiomeInventory();
        var rivers = new SkyforgeClusterBiomeInventory();
        for (var p : air.stream().sorted().toList()) {
            var biome = level.getBiome(p);
            caves.observe(biome);
            if (biome.is(Biomes.LUSH_CAVES)) {
                if (lush++ == 0) metrics.put(prefix + "LushAt", p.toShortString());
            } else if (biome.is(Biomes.DRIPSTONE_CAVES)) {
                if (drip++ == 0) metrics.put(prefix + "DripAt", p.toShortString());
            }
        }
        for (long key : water.stream().mapToLong(Long::longValue).sorted().toArray()) {
            var p = BlockPos.of(key);
            var biome = level.getBiome(p);
            rivers.observe(biome);
            if (biome.is(Biomes.RIVER) && river++ == 0)
                metrics.put(prefix + "RiverAt", p.toShortString());
        }
        metrics.put(prefix + "Lush", lush);
        metrics.put(prefix + "Drip", drip);
        metrics.put(prefix + "River", river);
        caves.record(label + "InventoryCave");
        rivers.record(label + "InventoryWater");
        SkyforgeAutomatedAcceptanceHarness.record(metrics);
    }
}
