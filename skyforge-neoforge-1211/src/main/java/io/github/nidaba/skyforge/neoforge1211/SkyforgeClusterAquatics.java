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

/** Write-buffered view for vanilla lake and stream seagrass features only. */
final class SkyforgeClusterAquatics {
    private final Map<Long, Integer> floors = new HashMap<>();
    private final Map<BlockPos, BlockState> plants = new HashMap<>();
    private final Set<Long> water;
    private final ServerLevel level;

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
                    case "getHeight" -> floors.getOrDefault(BlockPos.asLong((int) args[1], 0, (int) args[2]), y + 2);
                    case "getBlockState" -> read((BlockPos) args[0]);
                    case "getFluidState" -> read((BlockPos) args[0]).getFluidState();
                    case "setBlock" -> stage((BlockPos) args[0], (BlockState) args[1]);
                    default -> throw new UnsupportedOperationException(method.toString());
                });
    }
}
