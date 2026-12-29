package io.github.nidaba.skyforge.neoforge1211;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.AquaticFeatures;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/** Write-buffered view for vanilla lake and stream seagrass features only. */
final class SkyforgeClusterAquatics {
    private final Map<Long, Integer> floors = new HashMap<>();
    private final Map<BlockPos, BlockState> plants = new HashMap<>();
    private final Set<Long> water;
    private final ServerLevel level;
    private final Map<Long, Biome> habitats = new HashMap<>();
    private PlacedFeature current;

    SkyforgeClusterAquatics(ServerLevel level, Set<Long> water) {
        this.level = level;
        this.water = water;
    }

    SkyforgeClusterAquatics(ServerLevel level, Set<Long> water, int y) {
        this(level, water);
        for (long key : water) {
            var p = BlockPos.of(key);
            if (p.getY() < y && p.getY() >= y - 4 && !water.contains(p.below().asLong())) {
                floors.put(BlockPos.asLong(p.getX(), 0, p.getZ()), p.getY());
            }
        }
    }

    private BlockState read(BlockPos p) {
        if (current != null && water.contains(p.asLong())
                && !habitats.get(p.asLong()).getGenerationSettings().hasFeature(current))
            return Blocks.AIR.defaultBlockState();
        if (plants.containsKey(p)) return plants.get(p);
        if (!water.contains(p.asLong()) && !water.contains(p.above().asLong())) return Blocks.AIR.defaultBlockState();
        return level.getBlockState(p);
    }

    private boolean stage(BlockPos p, BlockState state) {
        if (!water.contains(p.asLong()) || !read(p).is(Blocks.WATER)
                || !(state.is(Blocks.SEAGRASS) || state.is(Blocks.TALL_SEAGRASS))) {
            throw new IllegalStateException("Aquatic feature escaped lake at " + p);
        }
        plants.put(p.immutable(), state);
        return true;
    }

    // Resolve the same zoomed field used for presentation before publishing
    // the palette. Shared feature keys get one placement pass per origin.
    Map<BlockPos, BlockState> planBiomes(ResourceKey<Biome> land, int y) {
        var registry = level.registryAccess().registryOrThrow(Registries.BIOME);
        // The island palette and heightmap are stable until this plan returns.
        // Preserve vanilla zoom per block but resolve each sampled quart once.
        var quarts = new HashMap<Long, net.minecraft.core.Holder<Biome>>();
        var zoom = level.getBiomeManager().withDifferentSource((qx, qy, qz) -> {
            long key = BlockPos.asLong(qx, qy, qz);
            var cached = quarts.get(key);
            if (cached != null) return cached;
            var pos = new ChunkPos(qx >> 2, qz >> 2);
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(pos).orElse(null);
            var biome = ground == null ? land : ground.field.at(qx, qy, qz, land);
            if (!biome.equals(land) && SkyforgeClusterBiomeField.exposed(
                    level.getChunkSource().getChunkNow(pos.x, pos.z), qx, qy, qz)) biome = land;
            var resolved = registry.getHolderOrThrow(biome);
            quarts.put(key, resolved);
            return resolved;
        });
        var chunks = new java.util.TreeMap<Long, java.util.List<BlockPos>>();
        for (long key : water.stream().sorted().toList()) {
            var p = BlockPos.of(key);
            var biome = zoom.getBiome(p).value();
            habitats.put(key, biome);
            if (water.contains(p.below().asLong())) continue;
            floors.put(BlockPos.asLong(p.getX(), 0, p.getZ()), p.getY());
            chunks.computeIfAbsent(new ChunkPos(p).toLong(), unused -> new java.util.ArrayList<>()).add(p);
        }
        var view = view(y);
        var generator = level.getChunkSource().getGenerator();
        int step = GenerationStep.Decoration.VEGETAL_DECORATION.ordinal();
        for (var entry : chunks.entrySet()) {
            var features = new java.util.TreeMap<String, PlacedFeature>();
            for (var biome : entry.getValue().stream().map(p -> habitats.get(p.asLong())).distinct().toList()) {
                var steps = biome.getGenerationSettings().features();
                if (steps.size() <= step) continue;
                for (var holder : steps.get(step)) {
                    var placed = holder.value();
                    if (placed.feature().value().feature() == Feature.SEAGRASS)
                        holder.unwrapKey().ifPresent(key -> features.put(key.location().toString(), placed));
                }
            }
            var chunk = new ChunkPos(entry.getKey());
            var origin = new BlockPos(chunk.getMinBlockX(), y, chunk.getMinBlockZ());
            for (var recipe : features.entrySet()) {
                current = recipe.getValue();
                var random = RandomSource.create(level.getSeed() ^ recipe.getKey().hashCode()).forkPositional().at(origin);
                var context = new net.minecraft.world.level.levelgen.placement.PlacementContext(
                        view, generator, java.util.Optional.of(current));
                // Sample a real eligible bed column in the bounded island footprint
                // instead of taking a single random shot at the whole chunk.
                var beds = entry.getValue().stream().filter(p ->
                        habitats.get(p.asLong()).getGenerationSettings().hasFeature(current)).toList();
                if (beds.isEmpty()) continue;
                var positions = java.util.stream.Stream.of(beds.get(random.nextInt(beds.size())));
                for (var modifier : current.placement()) {
                    if (modifier instanceof net.minecraft.world.level.levelgen.placement.BiomeFilter
                            || modifier instanceof net.minecraft.world.level.levelgen.placement.InSquarePlacement) continue;
                    positions = positions.flatMap(p -> modifier.getPositions(context, random, p));
                }
                positions.forEach(p -> {
                    if (water.contains(p.asLong()) && habitats.get(p.asLong()).getGenerationSettings().hasFeature(current))
                        current.feature().value().place(view, generator, random, p);
                });
            }
        }
        current = null;
        return plants;
    }

    Map<BlockPos, BlockState> plan(SkyforgeClusterWaterSurvey survey, int y) {
        var feature = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE)
                .getHolderOrThrow(AquaticFeatures.SEAGRASS_SHORT).value();
        if (feature.feature() != Feature.SEAGRASS) throw new IllegalStateException("Unexpected seagrass feature");
        var view = view(y);
        for (long key : floors.keySet().stream().sorted().toList()) {
            var p = BlockPos.of(key).above(floors.get(key));
            int depth = survey.depth(p.getX(), p.getZ());
            if (depth == 0 || depth > 6) continue;
            var random = RandomSource.create(level.getSeed() ^ p.asLong());
            if (random.nextInt(5) < 2) feature.place(view, level.getChunkSource().getGenerator(), random, p);
        }
        return plants;
    }

    // The river bed has multiple water elevations. Use the registered single
    // plant feature only at surveyed bottom cells, avoiding ocean-floor offsets.
    Map<BlockPos, BlockState> planStream(SkyforgeClusterWaterSurvey survey) {
        var feature = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE)
                .getHolderOrThrow(AquaticFeatures.SEAGRASS_SIMPLE).value();
        if (feature.feature() != Feature.SIMPLE_BLOCK) throw new IllegalStateException("Unexpected stream plant");
        var view = view(0);
        for (long key : water.stream().sorted().toList()) {
            var p = BlockPos.of(key);
            int depth = survey.depth(p.getX(), p.getZ());
            var random = RandomSource.create(level.getSeed() ^ key);
            if (depth >= 2 && depth <= 6 && random.nextInt(4) == 0) {
                feature.place(view, level.getChunkSource().getGenerator(), random, p);
            }
        }
        return plants;
    }

    private WorldGenLevel view(int y) {
        return (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "ensureCanWrite" -> water.contains(((BlockPos) args[0]).asLong());
                    case "getMinBuildHeight" -> level.getMinBuildHeight();
                    case "getHeight" -> args == null ? level.getHeight()
                            : floors.getOrDefault(BlockPos.asLong((int) args[1], 0, (int) args[2]), y + 2);
                    case "getBlockState" -> read((BlockPos) args[0]);
                    case "getFluidState" -> read((BlockPos) args[0]).getFluidState();
                    case "setBlock" -> stage((BlockPos) args[0], (BlockState) args[1]);
                    default -> throw new UnsupportedOperationException(method.toString());
                });
    }
}
