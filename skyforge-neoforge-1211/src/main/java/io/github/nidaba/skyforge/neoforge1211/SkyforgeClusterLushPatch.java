package io.github.nidaba.skyforge.neoforge1211;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.placement.CavePlacements;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;

/** Give the registered vegetation patches only the connected chamber and
 * its immediate floor/ceiling. No writes reach the live level during planning. */
final class SkyforgeClusterLushPatch {
    private final ServerLevel level;
    private final Set<BlockPos> air;
    private final Set<BlockPos> rock = new HashSet<>();
    private final Map<BlockPos, BlockState> staged;

    private SkyforgeClusterLushPatch(ServerLevel level, Set<BlockPos> air,
            Predicate<BlockPos> ownedRock, Map<BlockPos, BlockState> staged) {
        this.level = level;
        this.air = air;
        this.staged = staged;
        for (var p : air) for (var d : Direction.Plane.VERTICAL) {
            var q = p.relative(d);
            if (!air.contains(q) && ownedRock.test(q) && SkyforgeClusterGeology.host(level.getBlockState(q)))
                rock.add(q);
        }
    }

    static boolean plant(BlockState state) {
        return state.is(Blocks.AZALEA) || state.is(Blocks.FLOWERING_AZALEA) || state.is(Blocks.MOSS_CARPET)
                || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS)
                || state.is(Blocks.CAVE_VINES) || state.is(Blocks.CAVE_VINES_PLANT);
    }

    static BlockPos anchor(Set<BlockPos> chamber, Set<BlockPos> rock, Direction direction) {
        // Prefer a broad contiguous face over a lip or a one-cell crevice.
        BlockPos best = null;
        int score = -1;
        for (var p : chamber) {
            if (!rock.contains(p.relative(direction)) || !chamber.contains(p.relative(direction.getOpposite()))) continue;
            int neighbors = 0;
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
                var q = p.offset(x, 0, z);
                if (chamber.contains(q) && rock.contains(q.relative(direction))) neighbors++;
            }
            if (neighbors > score || (neighbors == score && p.compareTo(best) < 0)) {
                score = neighbors;
                best = p;
            }
        }
        return best;
    }

    static Map<BlockPos, BlockState> plan(ServerLevel level, Set<BlockPos> cave, Predicate<BlockPos> ownedRock) {
        var result = new HashMap<BlockPos, BlockState>();
        var remaining = new LinkedHashSet<BlockPos>();
        for (var p : cave) {
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(p)).orElseThrow();
            if (Biomes.LUSH_CAVES.equals(ground.field.at(p.getX() >> 2, p.getY() >> 2, p.getZ() >> 2, null))
                    && level.getBlockState(p).isAir()) remaining.add(p);
        }
        var registry = level.registryAccess().registryOrThrow(Registries.PLACED_FEATURE);
        var biome = level.registryAccess().registryOrThrow(Registries.BIOME)
                .getHolderOrThrow(Biomes.LUSH_CAVES).value().getGenerationSettings();
        while (!remaining.isEmpty()) {
            var chamber = SkyforgeClusterProviderPassage.take(remaining, Integer.MAX_VALUE);
            if (chamber.size() < 32) continue;
            var patch = new SkyforgeClusterLushPatch(level, chamber, ownedRock, result);
            var view = patch.view();
            for (var d : Direction.Plane.VERTICAL) {
                var key = d == Direction.DOWN ? CavePlacements.LUSH_CAVES_VEGETATION
                        : CavePlacements.LUSH_CAVES_CEILING_VEGETATION;
                var placed = registry.getHolderOrThrow(key).value();
                var feature = placed.feature().value();
                if (!biome.hasFeature(placed) || feature.feature() != Feature.VEGETATION_PATCH) continue;
                var origin = anchor(chamber, patch.rock, d);
                if (origin == null) continue;
                var random = RandomSource.create(level.getSeed() ^ key.location().toString().hashCode())
                        .forkPositional().at(origin);
                feature.place(view, level.getChunkSource().getGenerator(), random, origin);
            }
        }
        return result;
    }

    private BlockState read(BlockPos p) {
        if (!air.contains(p) && !rock.contains(p)) return Blocks.BEDROCK.defaultBlockState();
        var state = staged.get(p);
        if (state != null) return state;
        // The column feature tests literal AIR. These validated passage cells use CAVE_AIR.
        return air.contains(p) ? Blocks.AIR.defaultBlockState() : level.getBlockState(p);
    }

    private boolean stage(BlockPos p, BlockState state) {
        if (state.is(Blocks.MOSS_BLOCK) ? !rock.contains(p) : !air.contains(p) || !plant(state))
            throw new IllegalStateException("Invalid lush patch write at " + p);
        return staged.putIfAbsent(p.immutable(), state) == null;
    }

    @SuppressWarnings("unchecked")
    private WorldGenLevel view() {
        return (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getMinBuildHeight" -> level.getMinBuildHeight();
                    case "getHeight" -> level.getHeight();
                    case "ensureCanWrite" -> air.contains(args[0]);
                    case "getBlockState" -> read((BlockPos) args[0]);
                    case "getFluidState" -> read((BlockPos) args[0]).getFluidState();
                    case "isEmptyBlock" -> read((BlockPos) args[0]).isAir();
                    case "isStateAtPosition" -> ((Predicate<BlockState>) args[1]).test(read((BlockPos) args[0]));
                    case "setBlock" -> stage((BlockPos) args[0], (BlockState) args[1]);
                    default -> throw new UnsupportedOperationException(method.toString());
                });
    }
}
