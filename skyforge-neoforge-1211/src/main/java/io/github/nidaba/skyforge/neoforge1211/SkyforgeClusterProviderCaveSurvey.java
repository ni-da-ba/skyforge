package io.github.nidaba.skyforge.neoforge1211;

import io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.block.Blocks;

/** One fresh acceptance JVM per provider. No chunk references, generation requests or block writes. */
final class SkyforgeClusterProviderCaveSurvey {
    private static final Map<ChunkPos, Sample> SAMPLES = new ConcurrentHashMap<>();
    private static final Map<String, ChunkPos> CONTROL = Map.of(
            "Massif", new ChunkPos(4, 4), "Tableland", new ChunkPos(-48, 0),
            "Spine", new ChunkPos(-24, 0), "Basin", new ChunkPos(24, 0), "Lobed", new ChunkPos(48, 0));
    private static final ChunkPos MASSIF = new ChunkPos(-2, -2);
    private static final ChunkPos BASIN = new ChunkPos(22, -4);

    private static boolean inside(ChunkPos p, ChunkPos origin) {
        return p.x >= origin.x && p.x < origin.x + 4 && p.z >= origin.z && p.z < origin.z + 4;
    }

    static Sample observe(ProtoChunk chunk, NoiseBasedChunkGenerator generator) {
        var pos = chunk.getPos();
        boolean basin = Boolean.getBoolean(SkyforgeNeoForge1211DevRuntime.ALPHA_CLUSTER_REVIEW_PROPERTY)
                && inside(pos, BASIN);
        boolean wanted = SkyforgeAutomatedAcceptanceHarness.serverMode() && switch (SkyforgeAutomatedAcceptanceHarness.caseId()) {
            case "sf-imp-0054-tectonic-vanilla", "sf-imp-0054-tectonic-treatment" -> CONTROL.containsValue(pos);
            case "sf-imp-0054-modded-biome" ->
                    Boolean.getBoolean(SkyforgeNeoForge1211DevRuntime.ALPHA_CLUSTER_REVIEW_PROPERTY)
                            && inside(pos, MASSIF);
            default -> false;
        };
        if (!wanted && !basin) return null;
        var sample = capture(chunk, generator);
        if (wanted) SAMPLES.put(pos, sample);
        return basin ? sample : null;
    }

    static Sample capture(ProtoChunk chunk, NoiseBasedChunkGenerator generator) {
        var pos = chunk.getPos();
        int bottom = Math.max(chunk.getMinBuildHeight(), generator.getMinY());
        int limit = Math.min(chunk.getMaxBuildHeight(), generator.getMinY() + generator.getGenDepth());
        var sample = new Sample(pos, bottom);
        if (SkyforgeClusterSummits.hub()) sample.habitats = SkyforgeClusterCaveHabitat.capture(chunk, bottom, limit);
        var cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 256; i++) {
            for (int y = limit - 1; y >= bottom; y--) {
                var state = chunk.getBlockState(cursor.set(pos.getMinBlockX() + (i & 15), y,
                        pos.getMinBlockZ() + (i >> 4)));
                var fluid = state.getFluidState();
                if (sample.roof[i] != Integer.MIN_VALUE && state.is(Blocks.WATER) && fluid.isSource())
                    sample.waterSources.set(i + 256 * (y - bottom));
                sample.visit(i, y, state.isAir(), !fluid.isEmpty(), fluid.is(FluidTags.LAVA));
            }
        }
        return sample;
    }

    static final class Sample {
        final ChunkPos pos;
        final int bottom;
        final int[] roof = new int[256];
        final BitSet dry = new BitSet();
        final BitSet rock = new BitSet();
        final BitSet carved = new BitSet();
        final BitSet waterSources = new BitSet();
        byte[] habitats = new byte[0];
        int shallow, middle, deep, wet, lava;

        Sample(ChunkPos pos, int bottom) {
            this.pos = pos;
            this.bottom = bottom;
            Arrays.fill(roof, Integer.MIN_VALUE);
        }

        // Descending scan. A roof excludes open sky and ocean water, but can include overhangs.
        void visit(int i, int y, boolean air, boolean fluid, boolean molten) {
            if (!air && !fluid) rock.set(i + 256 * (y - bottom));
            if (roof[i] == Integer.MIN_VALUE) {
                if (!air && !fluid) roof[i] = y;
            } else if (fluid) {
                if (molten) lava++;
                else wet++;
            } else if (air) {
                dry.set(i + 256 * (y - bottom));
                int depth = roof[i] - y;
                if (depth <= 16) shallow++;
                else if (depth <= 48) middle++;
                else deep++;
            }
        }

        void project(int shift, Predicate<BlockPos> allowed, Set<BlockPos> out) {
            for (int k = dry.nextSetBit(0); k >= 0; k = dry.nextSetBit(k + 1)) {
                var p = new BlockPos(pos.getMinBlockX() + (k & 15), bottom + (k >> 8) + shift,
                        pos.getMinBlockZ() + ((k >> 4) & 15));
                if (allowed.test(p)) out.add(p);
            }
        }
    }

    private static Sample require(ChunkPos pos) {
        var sample = SAMPLES.get(pos);
        if (sample == null) throw new IllegalStateException("Missing provider noise sample " + pos);
        return sample;
    }

    private static String route(Set<BlockPos> air) {
        var best = SkyforgeClusterCaveRoute.best(air);
        return "dry=" + air.size() + ",floor=" + best.floorCells() + ",span=" + best.span();
    }

    static void controls(Map<String, Object> evidence) {
        CONTROL.forEach((name, pos) -> {
            var sample = require(pos);
            var air = new HashSet<BlockPos>();
            sample.project(0, p -> true, air);
            evidence.put("providerCave" + name, route(air) + ",depth1to16=" + sample.shallow
                    + ",depth17to48=" + sample.middle + ",deeper=" + sample.deep
                    + ",wet=" + sample.wet + ",lava=" + sample.lava);
        });
    }

    static void cluster(ServerLevel level, SkyIslandWorldVolumeId massif, SkyIslandWorldVolumeId basin) {
        survey(level, massif, MASSIF, "providerCaveMassif");
        survey(level, basin, BASIN, "providerCaveBasin");
    }

    record Window(Sample[] samples, int count, int shift) {}

    static Window basin(ServerLevel level, SkyIslandWorldVolumeId owner) {
        return window(level, owner, BASIN);
    }

    private static Window window(ServerLevel level, SkyIslandWorldVolumeId owner, ChunkPos origin) {
        int[] delta = new int[4096];
        int count = 0;
        var samples = new Sample[16];
        for (int j = 0; j < 16; j++) {
            var pos = new ChunkPos(origin.x + j % 4, origin.z + j / 4);
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(pos).orElseThrow();
            var sample = origin.equals(BASIN) ? ground.caveSample : require(pos);
            if (sample == null) return null;
            samples[j] = sample;
            for (int i = 0; i < 256; i++) {
                if (sample.roof[i] == Integer.MIN_VALUE) continue;
                var top = ground.firstFree(owner, pos.getMinBlockX() + (i & 15), pos.getMinBlockZ() + (i >> 4),
                        level.getMinBuildHeight(), level.getHeight());
                if (top.isPresent()) delta[count++] = ground.caveDatum(i, top.getAsInt() - 1) - sample.roof[i];
            }
        }
        if (count == 0) return null;
        Arrays.sort(delta, 0, count);
        // One rigid translation across all 16 chunks. Per-column warping would split passages.
        return new Window(samples, count, delta[count / 2]);
    }

    private static void survey(ServerLevel level, SkyIslandWorldVolumeId owner, ChunkPos origin, String key) {
        var window = window(level, owner, origin);
        if (window == null) throw new IllegalStateException("Missing provider window " + key);
        int shift = window.shift();
        int count = window.count();
        var samples = window.samples();
        var lake = SkyforgeClusterLake.data(level);
        var checked = new HashMap<BlockPos, Boolean>();
        Predicate<BlockPos> solid = p -> checked.computeIfAbsent(p, q -> {
            var pos = new ChunkPos(q);
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(pos);
            if (ground.isEmpty() || !ground.get().owns(owner, q) || lake.contains(q) || lake.cave().protects(q))
                return false;
            var chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk == null) throw new IllegalStateException("Unloaded provider survey shell " + pos);
            var state = chunk.getBlockState(q);
            return state.getFluidState().isEmpty() && state.isCollisionShapeFullBlock(level, q);
        });
        var air = new HashSet<BlockPos>();
        for (var sample : samples) sample.project(0, p -> true, air);
        var result = new StringBuilder("columns=" + count + ",source:" + route(air));
        for (int offset : new int[] {-16, 0, 16}) {
            air.clear();
            for (var sample : samples) {
                sample.project(shift + offset, p -> solid.test(p) && level.getBlockState(p).is(Blocks.STONE)
                        && SkyforgeClusterCave.buffered(p, solid), air);
            }
            result.append(";shift=").append(shift + offset).append(",").append(route(air));
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(key, result.toString()));
    }
}
