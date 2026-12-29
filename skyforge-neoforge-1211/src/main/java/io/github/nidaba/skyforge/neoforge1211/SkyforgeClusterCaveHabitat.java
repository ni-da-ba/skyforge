package io.github.nidaba.skyforge.neoforge1211;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.CaveFeatures;
import net.minecraft.data.worldgen.placement.CavePlacements;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.MultifaceGrowthConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleRandomFeatureConfiguration;

/** Resolve native placement candidates against the same quarts sent to clients. */
final class SkyforgeClusterCaveHabitat {
    private static final int LICHEN = 1, DRIP = 2, BLOSSOM = 4;

    private static byte mask(Biome biome) {
        int flags = 0;
        for (var step : biome.getGenerationSettings().features()) for (var f : step) {
            if (f.is(CavePlacements.GLOW_LICHEN)) flags |= LICHEN;
            if (f.is(CavePlacements.POINTED_DRIPSTONE)) flags |= DRIP;
            if (f.is(CavePlacements.SPORE_BLOSSOM)) flags |= BLOSSOM;
        }
        return (byte) flags;
    }

    static byte[] capture(ProtoChunk chunk, int bottom, int limit) {
        var masks = new HashMap<Biome, Byte>();
        byte[] data = new byte[16 * ((limit - bottom + 3) / 4)];
        for (int y = bottom; y < limit; y += 4) {
            var section = chunk.getSection(chunk.getSectionIndex(y));
            for (int i = 0; i < 16; i++) {
                var biome = section.getNoiseBiome(i & 3, (y >> 2) & 3, i >> 2);
                int identity = biome.is(net.minecraft.world.level.biome.Biomes.LUSH_CAVES)
                        ? SkyforgeClusterBiomeField.LUSH : biome.is(net.minecraft.world.level.biome.Biomes.DRIPSTONE_CAVES)
                        ? SkyforgeClusterBiomeField.DRIPSTONE : 0;
                data[(y - bottom) * 4 + i] = (byte) (identity
                        | masks.computeIfAbsent(biome.value(), SkyforgeClusterCaveHabitat::mask));
            }
        }
        return data;
    }

    static int lookup(SkyforgeClusterProviderCaveSurvey.Sample sample, BlockPos p, int shift) {
        return lookup(sample.habitats, sample.bottom + shift, p);
    }

    static int lookup(byte[] habitats, int bottom, BlockPos p) {
        int layer = (p.getY() - bottom) >> 2;
        int index = layer * 16 + (p.getZ() & 12) + ((p.getX() & 15) >> 2);
        return index < 0 || index >= habitats.length ? 0 : habitats[index];
    }

    static boolean decoration(BlockState state) {
        return state.is(Blocks.GLOW_LICHEN) || state.is(Blocks.SPORE_BLOSSOM) || state.is(Blocks.POINTED_DRIPSTONE)
                || state.is(Blocks.DRIPSTONE_BLOCK)
                || SkyforgeClusterLushPatch.plant(state);
    }

    // Run count, spread, source height and offset modifiers in source space.
    // Scan and depth filters require the final island, and BiomeFilter would
    // see the old palette until the completed chunk is published.
    private static boolean deferred(net.minecraft.world.level.levelgen.placement.PlacementModifier modifier) {
        return modifier instanceof net.minecraft.world.level.levelgen.placement.BiomeFilter
                || modifier instanceof net.minecraft.world.level.levelgen.placement.EnvironmentScanPlacement
                || modifier instanceof net.minecraft.world.level.levelgen.placement.SurfaceRelativeThresholdFilter;
    }

    // Unknown placement modifiers may read live terrain. In that case sample
    // the entire recipe after excavation, as on the ordinary path.
    static boolean canStage(ServerLevel level) {
        var registry = level.registryAccess().registryOrThrow(Registries.PLACED_FEATURE);
        for (var key : java.util.List.of(CavePlacements.GLOW_LICHEN, CavePlacements.POINTED_DRIPSTONE,
                CavePlacements.SPORE_BLOSSOM)) {
            for (var modifier : registry.getHolderOrThrow(key).value().placement()) {
                if (deferred(modifier)) break;
                if (!(modifier instanceof net.minecraft.world.level.levelgen.placement.CountPlacement
                        || modifier instanceof net.minecraft.world.level.levelgen.placement.InSquarePlacement
                        || modifier instanceof net.minecraft.world.level.levelgen.placement.HeightRangePlacement
                        || modifier instanceof net.minecraft.world.level.levelgen.placement.RandomOffsetPlacement
                        || modifier instanceof net.minecraft.world.level.levelgen.placement.RarityFilter)) return false;
            }
        }
        return true;
    }

    static void collect(ServerLevel level, int datum, Set<BlockPos> cave, Iterable<Long> chunks,
            Map<BlockPos, Integer> sites) {
        var registry = level.registryAccess().registryOrThrow(Registries.PLACED_FEATURE);
        var generator = level.getChunkSource().getGenerator();
        for (var key : java.util.List.of(CavePlacements.GLOW_LICHEN, CavePlacements.POINTED_DRIPSTONE,
                CavePlacements.SPORE_BLOSSOM)) {
            var placed = registry.getHolderOrThrow(key).value();
            int type = key.equals(CavePlacements.GLOW_LICHEN) ? LICHEN
                    : key.equals(CavePlacements.POINTED_DRIPSTONE) ? DRIP : BLOSSOM;
            var context = new net.minecraft.world.level.levelgen.placement.PlacementContext(
                    level, generator, java.util.Optional.of(placed));
            for (long packed : chunks) {
                var target = new ChunkPos(packed);
                var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(target).orElseThrow();
                var sample = ground.caveSample;
                if (sample == null) continue;
                var origin = new BlockPos(sample.pos.getMinBlockX(), sample.bottom, sample.pos.getMinBlockZ());
                var delta = new BlockPos(target.getMinBlockX() - origin.getX(), datum - ground.sourceWater,
                        target.getMinBlockZ() - origin.getZ());
                var random = RandomSource.create(level.getSeed() ^ key.location().toString().hashCode())
                        .forkPositional().at(origin);
                var stream = java.util.stream.Stream.of(origin);
                for (var modifier : placed.placement()) {
                    if (deferred(modifier)) break;
                    stream = stream.flatMap(p -> modifier.getPositions(context, random, p));
                }
                stream.forEach(source -> {
                    var p = source.offset(delta).immutable();
                    if (!cave.contains(p)) return;
                    if (type == DRIP || type == BLOSSOM) {
                        int scan = 0;
                        while (scan++ < 12 && cave.contains(p.above())) p = p.above();
                        if (cave.contains(p.above())) return;
                    }
                    var local = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(p)).orElseThrow();
                    if (type == LICHEN && !local.covered(p, 13)) return;
                    if (local.caveSample == null || (lookup(local.caveSample, p, datum - local.sourceWater) & type) == 0)
                        return;
                    sites.merge(p, type, (a, b) -> a | b);
                });
            }
        }
    }

    static Map<BlockPos, BlockState> plan(ServerLevel level, Set<BlockPos> cave, Map<BlockPos, Integer> sites, String label) {
        var registry = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE);
        var lichen = registry.getHolderOrThrow(CaveFeatures.GLOW_LICHEN).value();
        var drip = registry.getHolderOrThrow(CaveFeatures.POINTED_DRIPSTONE).value();
        var blossom = registry.getHolderOrThrow(CaveFeatures.SPORE_BLOSSOM).value();
        var result = new HashMap<BlockPos, BlockState>();
        var positions = RandomSource.create(level.getSeed()).forkPositional();
        int common = 0, mineral = 0, lush = 0;
        for (var p : sites.keySet().stream().sorted().toList()) {
            int flags = sites.get(p);
            if ((flags & (DRIP | BLOSSOM)) != 0) {
                var local = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(p)).orElseThrow();
                var biome = local.field.at(p.getX() >> 2, p.getY() >> 2, p.getZ() >> 2, null);
                if (!net.minecraft.world.level.biome.Biomes.DRIPSTONE_CAVES.equals(biome)) flags &= ~DRIP;
                if (!net.minecraft.world.level.biome.Biomes.LUSH_CAVES.equals(biome)) flags &= ~BLOSSOM;
            }
            if ((flags & LICHEN) != 0) common++;
            if ((flags & DRIP) != 0) mineral++;
            if ((flags & BLOSSOM) != 0) lush++;
            if (flags == 0 || result.containsKey(p)) continue;
            var random = positions.at(p);
            var ceiling = p.above();
            if (!cave.contains(ceiling) && cave.contains(p.below()) && cave.contains(p.below(2))
                    && cave.contains(p.below(3)) && SkyforgeClusterGeology.host(level.getBlockState(ceiling))) {
                if ((flags & DRIP) != 0 && drip.config() instanceof SimpleRandomFeatureConfiguration selector) {
                    var tip = selector.features.get(random.nextInt(selector.features.size())).value().feature().value();
                    if (!result.containsKey(p.below()) && tip.feature() == Feature.POINTED_DRIPSTONE
                            && tip.place(ceilingView(level, p, result), level.getChunkSource().getGenerator(), random, p))
                        continue;
                }
                if ((flags & BLOSSOM) != 0 && blossom.config() instanceof
                        net.minecraft.world.level.levelgen.feature.configurations.SimpleBlockConfiguration config) {
                    var state = config.toPlace().getState(random, p);
                    if (state.is(Blocks.SPORE_BLOSSOM) && state.canSurvive(level, p)) {
                        result.put(p, state);
                        continue;
                    }
                }
            }
            if ((flags & LICHEN) == 0 || !(lichen.config() instanceof MultifaceGrowthConfiguration config)
                    || config.placeBlock != Blocks.GLOW_LICHEN) continue;
            for (var d : config.getShuffledDirections(random)) {
                if (!level.getBlockState(p.relative(d)).is(config.canBePlacedOn)) continue;
                var state = config.placeBlock.getStateForPlacement(level.getBlockState(p), level, p, d);
                if (state != null) {
                    result.put(p, state);
                    break;
                }
            }
        }
        if (SkyforgeAutomatedAcceptanceHarness.serverMode())
            SkyforgeAutomatedAcceptanceHarness.record(Map.of(label + "HabitatLichen", common,
                    label + "HabitatDripstone", mineral, label + "HabitatBlossom", lush));
        return result;
    }

    // Expose only the ceiling support and two empty tip cells to the native
    // feature. Its rock patch must never replace host geology or ore.
    private static WorldGenLevel ceilingView(ServerLevel level, BlockPos start, Map<BlockPos, BlockState> out) {
        return (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class}, (proxy, method, args) -> {
                    BlockPos p = (BlockPos) args[0];
                    boolean tip = p.equals(start) || p.equals(start.below());
                    return switch (method.getName()) {
                        case "ensureCanWrite" -> tip;
                        case "getBlockState" -> tip || p.equals(start.above())
                                ? out.getOrDefault(p, level.getBlockState(p)) : Blocks.BEDROCK.defaultBlockState();
                        case "isWaterAt" -> false;
                        case "setBlock" -> tip && ((BlockState) args[1]).is(Blocks.POINTED_DRIPSTONE)
                                && out.putIfAbsent(p.immutable(), (BlockState) args[1]) == null;
                        default -> throw new UnsupportedOperationException(method.toString());
                    };
                });
    }
}
