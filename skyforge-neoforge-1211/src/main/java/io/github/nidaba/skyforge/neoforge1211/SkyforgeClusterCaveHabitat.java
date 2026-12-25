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

/** Source quart feature membership follows the same translation as the cave.
 * This does not change the island's published biome palette. */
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
                var biome = section.getNoiseBiome(i & 3, (y >> 2) & 3, i >> 2).value();
                data[(y - bottom) * 4 + i] = masks.computeIfAbsent(biome, SkyforgeClusterCaveHabitat::mask);
            }
        }
        return data;
    }

    static int lookup(SkyforgeClusterProviderCaveSurvey.Sample sample, BlockPos p, int shift) {
        int layer = (p.getY() - shift - sample.bottom) >> 2;
        int index = layer * 16 + (p.getZ() & 12) + ((p.getX() & 15) >> 2);
        return index < 0 || index >= sample.habitats.length ? 0 : sample.habitats[index];
    }

    static boolean decoration(BlockState state) {
        return state.is(Blocks.GLOW_LICHEN) || state.is(Blocks.SPORE_BLOSSOM) || state.is(Blocks.POINTED_DRIPSTONE);
    }

    static Map<BlockPos, BlockState> plan(ServerLevel level, int water, Set<BlockPos> cave, String label) {
        var registry = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE);
        var lichen = registry.getHolderOrThrow(CaveFeatures.GLOW_LICHEN).value();
        var drip = registry.getHolderOrThrow(CaveFeatures.POINTED_DRIPSTONE).value();
        var blossom = registry.getHolderOrThrow(CaveFeatures.SPORE_BLOSSOM).value();
        var result = new HashMap<BlockPos, BlockState>();
        var positions = RandomSource.create(level.getSeed()).forkPositional();
        int common = 0, mineral = 0, lush = 0;
        for (var p : cave.stream().sorted().toList()) {
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(p)).orElse(null);
            if (ground == null || ground.caveSample == null) continue;
            int flags = lookup(ground.caveSample, p, water - ground.sourceWater);
            if ((flags & LICHEN) != 0) common++;
            if ((flags & DRIP) != 0) mineral++;
            if ((flags & BLOSSOM) != 0) lush++;
            if (flags == 0 || result.containsKey(p)) continue;
            var random = positions.at(p);
            int roll = random.nextInt(100);
            if (roll >= 18) continue;
            var ceiling = p.above();
            if (!cave.contains(ceiling) && cave.contains(p.below()) && cave.contains(p.below(2))
                    && cave.contains(p.below(3)) && SkyforgeClusterGeology.host(level.getBlockState(ceiling))) {
                if ((flags & DRIP) != 0 && drip.config() instanceof SimpleRandomFeatureConfiguration selector) {
                    var tip = selector.features.get(random.nextInt(selector.features.size())).value().feature().value();
                    if (!result.containsKey(p.below()) && tip.feature() == Feature.POINTED_DRIPSTONE
                            && tip.place(ceilingView(level, p, result), level.getChunkSource().getGenerator(), random, p))
                        continue;
                }
                if ((flags & BLOSSOM) != 0 && roll < 6 && blossom.config() instanceof
                        net.minecraft.world.level.levelgen.feature.configurations.SimpleBlockConfiguration config) {
                    var state = config.toPlace().getState(random, p);
                    if (state.is(Blocks.SPORE_BLOSSOM) && state.canSurvive(level, p)) {
                        result.put(p, state);
                        continue;
                    }
                }
            }
            if (roll >= 4 || (flags & LICHEN) == 0 || !(lichen.config() instanceof MultifaceGrowthConfiguration config)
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
