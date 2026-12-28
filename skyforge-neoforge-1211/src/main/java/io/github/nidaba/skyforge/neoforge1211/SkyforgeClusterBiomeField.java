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
    private final Set<Long> waterReads = new java.util.HashSet<>();

    static boolean varied(ResourceKey<Biome> base) {
        return base.equals(Biomes.MEADOW) || base.equals(Biomes.BIRCH_FOREST) || base.equals(Biomes.TAIGA);
    }

    static SkyforgeExactVolumeBiomeResolver uplands(SkyforgeClusterGround ground, net.minecraft.world.level.chunk.LevelChunk chunk,
            ResourceKey<Biome> base, SkyforgeClusterClimate climate) {
        int[] tops = new int[16];
        var columns = new java.util.ArrayList<ResourceKey<Biome>>(16);
        var keys = new java.util.LinkedHashSet<ResourceKey<Biome>>();
        for (int i = 0; i < 16; i++) {
            int x = chunk.getPos().getMinBlockX() + 4 * (i & 3) + 2;
            int z = chunk.getPos().getMinBlockZ() + 4 * (i >> 2) + 2;
            // Passage mouths can remove the original shell after the write mask
            // was captured. Ignore branches from previously populated neighbors.
            int top = ground.quartCenterTop(i);
            while (top >= chunk.getMinBuildHeight() && chunk.getBlockState(new BlockPos(x, top, z)).isAir()) top--;
            tops[i] = top;
            var selected = climate.region(base, top, x >> 2, z >> 2);
            columns.add(selected);
            if (top >= chunk.getMinBuildHeight()) keys.add(selected);
        }
        return new SkyforgeSurfaceBiomePalette() {
            public Set<ResourceKey<Biome>> surfaceKeys() {
                return java.util.Collections.unmodifiableSet(keys);
            }

            public ResourceKey<Biome> resolve(io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId owner,
                    int x, int y, int z) {
                if (!ground.contains(owner, x, z)) throw new IllegalArgumentException("Outside land field");
                int qx = x >> 2, qz = z >> 2;
                int index = (qx & 3) + 4 * (qz & 3);
                int top = tops[index];
                return ground.field.servesWater(qx, y >> 2, qz) || !surfaceCell(top, y)
                        ? base : columns.get(index);
            }
        };
    }

    // A sloping quart can contain a trunk origin above its first solid sample.
    // The entire cell must use the same recipe as its stored biome.
    static boolean surfaceCell(int top, int y) {
        return (y >> 2) >= (((long) top - 7) >> 2);
    }

    boolean servesWater(int x, int y, int z) {
        return waterReads.contains(BlockPos.asLong(x, y, z));
    }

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

    record Habitat(byte[] masks, int bottom) {}

    static Map<Long, Habitat> snapshot(long[] chunks, int datum) {
        var inputs = new HashMap<Long, Habitat>();
        for (long key : chunks) {
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(key)).orElse(null);
            if (ground == null || ground.caveSample == null) continue;
            var sample = ground.caveSample;
            inputs.put(key, new Habitat(sample.habitats.clone(), sample.bottom + datum - ground.sourceWater));
        }
        return inputs;
    }

    static Map<Long, int[]> votes(Set<BlockPos> cave, Set<BlockPos> submerged, Map<Long, Habitat> inputs) {
        var counts = new HashMap<Long, int[]>();
        for (var group : java.util.List.of(cave, submerged)) for (var p : group) {
            var habitat = inputs.get(ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4));
            if (habitat == null) continue;
            int mask = SkyforgeClusterCaveHabitat.lookup(habitat.masks, habitat.bottom, p);
            var votes = counts.computeIfAbsent(cell(p), unused -> new int[3]);
            if ((mask & LUSH) != 0) votes[0]++;
            if ((mask & DRIPSTONE) != 0) votes[1]++;
            votes[2]++;
        }
        return counts;
    }

    record Change(SkyforgeClusterBiomeField field, long key, ResourceKey<Biome> previous) {
        void restore() {
            if (previous == null) field.overrides.remove(key);
            else field.overrides.put(key, previous);
        }
    }

    static Set<BlockPos> publish(Map<Long, int[]> counts, java.util.List<Change> undo) {
        var lush = new java.util.TreeSet<BlockPos>();
        counts.forEach((key, votes) -> {
            var biome = choose(votes[0], votes[1], votes[2]);
            if (biome == null) return;
            var base = BlockPos.of(key).multiply(4);
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(base)).orElseThrow();
            if (!ground.buried(base) || ground.field.waterReads.contains(key)) return;
            undo.add(new Change(ground.field, key, ground.field.overrides.get(key)));
            ground.field.overrides.put(key, biome);
            if (biome.equals(Biomes.LUSH_CAVES)) lush.add(base);
        });
        return lush;
    }

    static void rivers(ServerLevel level, io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId owner,
            Set<Long> mask, Map<Long, Long> surfaces) {
        var columns = new HashMap<Long, Integer>();
        // Ask the actual zoom sampler which palette cell supplies each water
        // block. A cell may be in another section or chunk, even above the lake.
        var reads = new java.util.HashSet<Long>();
        var cursor = new BlockPos.MutableBlockPos();
        var river = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME)
                .getHolderOrThrow(Biomes.RIVER);
        var zoom = level.getBiomeManager().withDifferentSource((x, y, z) -> {
            reads.add(BlockPos.asLong(x, y, z));
            cursor.set(x, y, z);
            return river;
        });
        for (long packed : mask) {
            var p = BlockPos.of(packed);
            zoom.getBiome(p);
            boolean riverColumn = surfaces.containsKey(BlockPos.asLong(p.getX(), 0, p.getZ()));
            if (riverColumn) columns.merge(cursor.asLong(), 1 << ((p.getZ() & 3) * 4 + (p.getX() & 3)),
                    (a, b) -> a | b);
        }
        for (long key : reads) {
            var q = BlockPos.of(key);
            var pos = new ChunkPos(q.getX() >> 2, q.getZ() >> 2);
            SkyforgeNeoForge1211SurfaceStage.clusterGround(pos).filter(g -> g.belongsTo(owner))
                    .ifPresent(g -> g.field.waterReads.add(key));
        }
        columns.forEach((key, bits) -> {
            if (Integer.bitCount(bits) < 4) return;
            var base = BlockPos.of(key).multiply(4);
            // Mixed bed/water cells count when the whole footprint is submerged.
            // Keep shoreline cells with dry columns in the owner land biome.
            for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) {
                boolean wet = false;
                for (int dy = 0; dy < 4 && !wet; dy++) wet = mask.contains(base.offset(x, dy, z).asLong());
                if (!wet) return;
            }
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(base)).orElse(null);
            if (ground == null || !ground.belongsTo(owner)) return;
            ground.field.overrides.put(key, Biomes.RIVER);
        });
    }

    static void audit(ServerLevel level, String label, Set<BlockPos> air, Set<Long> water, ResourceKey<Biome> land) {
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
        int foreign = 0;
        for (long key : water.stream().mapToLong(Long::longValue).sorted().toArray()) {
            var p = BlockPos.of(key);
            var biome = level.getBiome(p);
            rivers.observe(biome);
            var state = level.getBlockState(p);
            if (state.is(net.minecraft.world.level.block.Blocks.SEAGRASS)
                    || state.is(net.minecraft.world.level.block.Blocks.TALL_SEAGRASS)) {
                var steps = biome.value().getGenerationSettings().features();
                int step = net.minecraft.world.level.levelgen.GenerationStep.Decoration.VEGETAL_DECORATION.ordinal();
                if (steps.size() <= step || steps.get(step).stream().noneMatch(f ->
                        f.value().feature().value().feature() == net.minecraft.world.level.levelgen.feature.Feature.SEAGRASS))
                    throw new IllegalStateException("Aquatic feature outside biome recipe at " + p);
            }
            if (!biome.is(Biomes.RIVER) && !biome.is(land)) {
                if (foreign++ == 0) metrics.put(prefix + "ForeignAt", p.toShortString());
            }
            if (biome.is(Biomes.RIVER) && river++ == 0)
                metrics.put(prefix + "RiverAt", p.toShortString());
        }
        metrics.put(prefix + "Lush", lush);
        metrics.put(prefix + "Drip", drip);
        metrics.put(prefix + "River", river);
        metrics.put(prefix + "ForeignWater", foreign);
        caves.record(label + "InventoryCave");
        rivers.record(label + "InventoryWater");
        SkyforgeAutomatedAcceptanceHarness.record(metrics);
    }
}
