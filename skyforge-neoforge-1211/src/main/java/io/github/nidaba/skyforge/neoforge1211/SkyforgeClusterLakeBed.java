package io.github.nidaba.skyforge.neoforge1211;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.MiscOverworldFeatures;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.configurations.DiskConfiguration;

/** Only the solid faces preflighted by the surface pool survey. No dry bank or cave writes. */
final class SkyforgeClusterLakeBed {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    static Map<BlockPos, Boolean> faces(Set<Long> water) {
        var faces = new HashMap<BlockPos, Boolean>();
        for (long key : water) {
            var p = BlockPos.of(key);
            for (var direction : Direction.values()) {
                if (direction == Direction.UP) continue;
                var q = p.relative(direction);
                if (!water.contains(q.asLong())) faces.merge(q, direction == Direction.DOWN, Boolean::logicalOr);
            }
        }
        return faces;
    }

    static Block material(BlockState state, boolean floor, int depth) {
        if (floor && (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) || state.is(Blocks.COARSE_DIRT))) {
            return depth <= 2 ? Blocks.CLAY : Blocks.DIRT;
        }
        return state.is(Blocks.DEEPSLATE) ? Blocks.STONE : state.getBlock();
    }

    // Smooth variation in world space across chunk edges, shared by bed and bank.
    static double patch(BlockPos p) {
        int x = p.getX(), z = p.getZ();
        return Math.sin(0.42 * x + Math.sin(z * 0.33)) + Math.cos(z * 0.59 - x * 0.24)
                + 0.45 * Math.sin(x * 1.27 + z * 0.93);
    }

    static Block sediment(net.minecraft.resources.ResourceLocation key, Block fallback, boolean supported) {
        if (key == null || !key.getNamespace().equals("minecraft")) return fallback;
        return switch (key.getPath()) {
            case "sand" -> supported ? Blocks.SAND : fallback;
            case "red_sand" -> supported ? Blocks.RED_SAND : fallback;
            case "gravel" -> supported ? Blocks.GRAVEL : fallback;
            case "clay" -> Blocks.CLAY;
            case "stone" -> Blocks.STONE;
            case "dirt", "grass_block" -> Blocks.DIRT;
            default -> fallback;
        };
    }

    static void finish(ServerLevel level, Set<Long> water, int y, SkyforgeClusterWaterSurvey survey, String prefix) {
        finish(level, water, y, survey, prefix, false, null, faces(water));
    }

    static void finish(ServerLevel level, Set<Long> water, int y, SkyforgeClusterWaterSurvey survey, String prefix,
            boolean landscape, net.minecraft.resources.ResourceKey<net.minecraft.world.level.biome.Biome> land,
            Map<BlockPos, Boolean> surfaces) {
        var original = new HashMap<BlockPos, BlockState>();
        int[] samples = {0, 0};
        try {
            surfaces.forEach((p, floor) -> {
                var state = level.getBlockState(p);
                var target = material(state, floor, y - p.getY());
                if (floor) {
                    var key = survey.sediment(p.getX(), p.getZ());
                    if (key != null) samples[0]++;
                    if (landscape || patch(p) > -0.35) {
                        var nativeBed = sediment(key, target,
                                level.getBlockState(p.below()).isCollisionShapeFullBlock(level, p.below()));
                        if (target != nativeBed) samples[1]++;
                        target = nativeBed;
                    }
                }
                if (state.is(target)) return;
                original.put(p, state);
                if (!level.setBlock(p, target.defaultBlockState(), FLAGS)) {
                    throw new IllegalStateException("Lake bed write failed at " + p);
                }
            });
            if (landscape && SkyforgeClusterSummits.enabled())
                deposits(level, surfaces, survey, original);
            boolean biomePlan = land != null && SkyforgeClusterSummits.hub();
            var aquatic = biomePlan ? new SkyforgeClusterAquatics(level, water)
                    : new SkyforgeClusterAquatics(level, water, y);
            var plants = biomePlan
                    ? aquatic.planBiomes(land, y) : aquatic.plan(survey, y);
            for (var p : plants.keySet().stream().sorted().toList()) {
                original.put(p, level.getBlockState(p));
                if (!level.setBlock(p, plants.get(p), FLAGS)) throw new IllegalStateException("Seagrass write at " + p);
            }
            SkyforgeAutomatedAcceptanceHarness.record(Map.of("native" + prefix + "Samples", samples[0],
                    "native" + prefix + "Changes", samples[1]));
        } catch (RuntimeException failure) {
            original.forEach((p, state) -> level.setBlock(p, state, FLAGS));
            throw failure;
        }
    }

    // Sample the registered disk sizes, projecting only onto verified wet
    // river floors. A full decoration pass can cross the bank or cut the shell.
    private static void deposits(ServerLevel level, Map<BlockPos, Boolean> surfaces,
            SkyforgeClusterWaterSurvey survey, Map<BlockPos, BlockState> original) {
        var registry = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE);
        var clay = registry.getHolderOrThrow(MiscOverworldFeatures.DISK_CLAY).value().config();
        var sand = registry.getHolderOrThrow(MiscOverworldFeatures.DISK_SAND).value().config();
        if (!(clay instanceof DiskConfiguration clayDisk) || !(sand instanceof DiskConfiguration sandDisk)) return;
        var floors = new HashMap<Long, BlockPos>();
        surfaces.forEach((p, floor) -> {
            if (floor && survey.river(p.getX(), p.getZ())) floors.put(BlockPos.asLong(p.getX(), 0, p.getZ()), p);
        });
        for (var center : floors.values().stream().sorted().toList()) {
            var random = RandomSource.create(level.getSeed() ^ (center.asLong() * 0x9E3779B97F4A7C15L));
            if (random.nextInt(96) != 0) continue;
            boolean sandy = random.nextBoolean();
            var disk = sandy ? sandDisk : clayDisk;
            int r = disk.radius().sample(random);
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > r * r) continue;
                var p = floors.get(BlockPos.asLong(center.getX() + dx, 0, center.getZ() + dz));
                if (p == null || Math.abs(p.getY() - center.getY()) > disk.halfHeight()) continue;
                var state = level.getBlockState(p);
                if (!state.is(Blocks.DIRT) && !state.is(Blocks.GRAVEL) && !state.is(Blocks.COARSE_DIRT)) continue;
                if (sandy && !level.getBlockState(p.below()).isCollisionShapeFullBlock(level, p.below())) continue;
                original.putIfAbsent(p, state);
                if (!level.setBlock(p, (sandy ? Blocks.SAND : Blocks.CLAY).defaultBlockState(), FLAGS))
                    throw new IllegalStateException("River sediment write failed at " + p);
            }
        }
    }

    static void verify(ServerLevel level, Set<Long> water, int y, String prefix) {
        verifyFaces(level, faces(water), y, prefix);
    }

    static void verifyFaces(ServerLevel level, Map<BlockPos, Boolean> faces, int y, String prefix) {
        int clay = 0;
        int sand = 0;
        int fallingFaces = 0;
        boolean audit = SkyforgeClusterSummits.hub() && SkyforgeAutomatedAcceptanceHarness.serverMode();
        BlockPos firstClay = null, firstSand = null;
        int grass = 0;
        int tall = 0;
        long digest = 0xcbf29ce484222325L;
        long materialDigest = digest;
        for (var p : faces.keySet().stream().sorted().toList()) {
            var state = level.getBlockState(p);
            if (audit && state.getBlock() instanceof net.minecraft.world.level.block.FallingBlock) {
                fallingFaces++;
                var base = p.below();
                while (base.getY() >= level.getMinBuildHeight()
                        && level.getBlockState(base).getBlock() instanceof net.minecraft.world.level.block.FallingBlock)
                    base = base.below();
                if (net.minecraft.world.level.block.FallingBlock.isFree(level.getBlockState(base)))
                    throw new IllegalStateException("Unstable sediment at " + p + " over " + base);
            }
            if (state.is(Blocks.DEEPSLATE) || (faces.get(p) && state.is(Blocks.GRASS_BLOCK))) {
                throw new IllegalStateException("Unfinished lake bed at " + p);
            }
            var plant = level.getBlockState(p.above());
            if (faces.get(p) && (plant.is(Blocks.SEAGRASS) || plant.is(Blocks.TALL_SEAGRASS))) {
                if (!plant.canSurvive(level, p.above())) {
                    throw new IllegalStateException("Unsupported aquatic plant at " + p);
                }
                if (plant.is(Blocks.TALL_SEAGRASS)) {
                    var upper = level.getBlockState(p.above(2));
                    if (!upper.is(Blocks.TALL_SEAGRASS) || !upper.canSurvive(level, p.above(2))) {
                        throw new IllegalStateException("Incomplete tall seagrass at " + p);
                    }
                    tall++;
                    digest ^= 0x721L;
                }
                grass++;
                digest ^= 0x51eaL;
            }
            if (state.is(Blocks.CLAY)) {
                clay++;
                if (firstClay == null) firstClay = p;
            }
            if (faces.get(p) && state.is(Blocks.SAND)) {
                sand++;
                if (firstSand == null) firstSand = p;
                if (SkyforgeClusterSummits.enabled()
                        && !level.getBlockState(p.below()).isCollisionShapeFullBlock(level, p.below()))
                    throw new IllegalStateException("Unsupported sand at " + p);
            }
            digest = (digest ^ p.asLong()) * 0x100000001b3L;
            digest = (digest ^ state.getBlock().getDescriptionId().hashCode()) * 0x100000001b3L;
            materialDigest = ((materialDigest ^ p.asLong()) * 0x100000001b3L
                    ^ state.getBlock().getDescriptionId().hashCode()) * 0x100000001b3L;
        }
        if (audit) SkyforgeAutomatedAcceptanceHarness.record(Map.of(prefix + "FallingFaces", fallingFaces));
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(prefix + "Clay", clay, prefix + "Sand", sand,
                prefix + "MaterialDigest", Long.toUnsignedString(materialDigest),
                prefix + "ClayAt", firstClay == null ? "none" : firstClay.toShortString(),
                prefix + "SandAt", firstSand == null ? "none" : firstSand.toShortString(), prefix + "Seagrass", grass,
                prefix + "Tall", tall, prefix + "Faces", faces.size(), prefix + "Digest", Long.toUnsignedString(digest)));
    }
}
