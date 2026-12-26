package io.github.nidaba.skyforge.neoforge1211;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.DripstoneClusterConfiguration;
import net.minecraft.world.level.levelgen.placement.*;

/** Discover features by generation step and implementation, independent of
 * biome and placed-feature names. Unhandled types never receive a live level. */
final class SkyforgeClusterInteriorRecipes {
    record Recipe(String name, PlacedFeature placed) {}

    static List<Recipe> entries(Biome biome, GenerationStep.Decoration stage) {
        var steps = biome.getGenerationSettings().features();
        var result = new ArrayList<Recipe>();
        if (stage.ordinal() >= steps.size()) return result;
        int index = 0;
        for (var f : steps.get(stage.ordinal())) {
            String name = f.unwrapKey().map(k -> k.location().toString()).orElse(stage.name() + "/" + index);
            index++;
            result.add(new Recipe(name, f.value()));
        }
        return result;
    }

    private final ServerLevel level;
    private final Set<BlockPos> cave;
    private final Map<BlockPos, BlockState> changes = new HashMap<>();
    private final Map<Long, Biome> cells = new HashMap<>();
    private final Map<Long, List<Biome>> chunks = new TreeMap<>();
    private PlacedFeature active;

    SkyforgeClusterInteriorRecipes(ServerLevel level, Set<BlockPos> cave, ResourceKey<Biome> land) {
        this.level = level;
        this.cave = cave;
        var registry = level.registryAccess().registryOrThrow(Registries.BIOME);
        for (var p : cave) {
            long key = SkyforgeClusterBiomeField.cell(p);
            if (cells.containsKey(key)) continue;
            var pos = new ChunkPos(p);
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(pos).orElseThrow();
            var biome = registry.getHolderOrThrow(ground.field.at(p.getX() >> 2, p.getY() >> 2, p.getZ() >> 2, land)).value();
            cells.put(key, biome);
            var local = chunks.computeIfAbsent(pos.toLong(), unused -> new ArrayList<>());
            if (!local.contains(biome)) local.add(biome);
        }
    }

    private boolean eligible(BlockPos p) {
        return cave.contains(p) && cells.get(SkyforgeClusterBiomeField.cell(p)).getGenerationSettings().hasFeature(active);
    }

    private BlockState read(BlockPos p) {
        var prior = changes.get(p);
        if (prior != null) return prior;
        if (cave.contains(p)) return eligible(p) ? level.getBlockState(p) : Blocks.BEDROCK.defaultBlockState();
        // Only reveal real rock immediately supporting the passage.
        if (cave.contains(p.above()) || cave.contains(p.below())) {
            var state = level.getBlockState(p);
            if (SkyforgeClusterGeology.host(state)) return state;
        }
        return Blocks.BEDROCK.defaultBlockState();
    }

    private boolean stage(BlockPos p, BlockState state) {
        if (!eligible(p) || !read(p).isAir() || !state.getFluidState().isEmpty()
                || !(state.is(Blocks.DRIPSTONE_BLOCK) || state.is(Blocks.POINTED_DRIPSTONE))) return false;
        changes.put(p.immutable(), state);
        return true;
    }

    @SuppressWarnings("unchecked")
    private WorldGenLevel view() {
        return (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "ensureCanWrite" -> eligible((BlockPos) args[0]);
                    case "getBlockState" -> read((BlockPos) args[0]);
                    case "isStateAtPosition" -> ((Predicate<BlockState>) args[1]).test(read((BlockPos) args[0]));
                    case "isWaterAt" -> false;
                    case "getHeight" -> level.getMaxBuildHeight();
                    case "setBlock" -> stage((BlockPos) args[0], (BlockState) args[1]);
                    default -> throw new UnsupportedOperationException(method.toString());
                });
    }

    private static boolean supported(PlacedFeature placed) {
        var type = placed.feature().value().feature();
        if (type != Feature.LARGE_DRIPSTONE && type != Feature.DRIPSTONE_CLUSTER) return false;
        return placed.placement().stream().allMatch(m -> m instanceof CountPlacement
                || m instanceof InSquarePlacement || m instanceof HeightRangePlacement || m instanceof BiomeFilter);
    }

    Map<BlockPos, BlockState> plan(int datum, String label) {
        var view = view();
        var generator = level.getChunkSource().getGenerator();
        int attempts = 0;
        var cache = new HashMap<Biome, List<Recipe>>();
        int discarded = 0;
        for (var step : List.of(GenerationStep.Decoration.LOCAL_MODIFICATIONS,
                GenerationStep.Decoration.UNDERGROUND_DECORATION)) {
            cache.clear();
            for (var entry : chunks.entrySet()) {
                var recipes = new java.util.LinkedHashMap<String, Recipe>();
                for (var biome : entry.getValue()) {
                    var occurrence = new HashMap<String, Integer>();
                    for (var recipe : cache.computeIfAbsent(biome, b -> entries(b, step))) {
                        if (!supported(recipe.placed())) continue;
                        var key = recipe.name() + "#" + occurrence.merge(recipe.name(), 1, Integer::sum);
                        recipes.putIfAbsent(key, recipe);
                    }
                }
                var target = new ChunkPos(entry.getKey());
                var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(target).orElseThrow();
                var sample = ground.caveSample;
                if (sample == null) continue;
                var origin = new BlockPos(sample.pos.getMinBlockX(), sample.bottom, sample.pos.getMinBlockZ());
                var delta = new BlockPos(target.getMinBlockX() - origin.getX(), datum - ground.sourceWater,
                        target.getMinBlockZ() - origin.getZ());
                for (var recipe : recipes.entrySet()) {
                    active = recipe.getValue().placed();
                    var random = RandomSource.create(level.getSeed() ^ recipe.getKey().hashCode()).forkPositional().at(origin);
                    var context = new PlacementContext(level, generator, java.util.Optional.of(active));
                    var stream = java.util.stream.Stream.of(origin);
                    for (var m : active.placement()) if (!(m instanceof BiomeFilter))
                        stream = stream.flatMap(p -> m.getPositions(context, random, p));
                    for (var src : stream.toList()) {
                        var p = src.offset(delta);
                        if (!eligible(p) || !read(p).isAir()) continue;
                        attempts++;
                        var feature = active.feature().value();
                        if (feature.config() instanceof DripstoneClusterConfiguration c) {
                            // Water belongs to the separately validated aquifer and surface masks.
                            var dry = new DripstoneClusterConfiguration(c.floorToCeilingSearchRange, c.height,
                                    c.radius, c.maxStalagmiteStalactiteHeightDiff, c.heightDeviation,
                                    c.dripstoneBlockLayerThickness, c.density, ConstantFloat.of(0),
                                    c.chanceOfDripstoneColumnAtMaxDistanceFromCenter,
                                    c.maxDistanceFromEdgeAffectingChanceOfDripstoneColumn,
                                    c.maxDistanceFromCenterAffectingHeightBias);
                            Feature.DRIPSTONE_CLUSTER.place(dry, view, generator, random, p);
                        } else feature.place(view, generator, random, p);
                    }
                }
            }
            if (step == GenerationStep.Decoration.LOCAL_MODIFICATIONS) {
                var rejected = unsupported(changes.keySet(), p -> !cave.contains(p)
                        && SkyforgeClusterGeology.host(level.getBlockState(p)));
                rejected.forEach(changes::remove);
                discarded = rejected.size();
            }
        }
        if (SkyforgeAutomatedAcceptanceHarness.serverMode())
            SkyforgeAutomatedAcceptanceHarness.record(Map.of(label + "InteriorAttempts", attempts,
                    label + "InteriorUnsupported", discarded));
        return changes;
    }

    static Set<BlockPos> unsupported(Set<BlockPos> solids, Predicate<BlockPos> support) {
        var remaining = new java.util.LinkedHashSet<>(solids);
        var rejected = new HashSet<BlockPos>();
        while (!remaining.isEmpty()) {
            var part = SkyforgeClusterProviderPassage.take(remaining, Integer.MAX_VALUE);
            if (part.stream().noneMatch(p -> support.test(p.below()) || support.test(p.above()))) rejected.addAll(part);
        }
        return rejected;
    }
}
