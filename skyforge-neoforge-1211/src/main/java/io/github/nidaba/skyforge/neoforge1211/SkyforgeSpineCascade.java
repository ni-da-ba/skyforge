package io.github.nidaba.skyforge.neoforge1211;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Fixed-seed inland discharge trial upstream of the Spine rim witness. */
record SkyforgeSpineCascade(BlockPos lip) {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    SkyforgeSpineCascade {
        if (lip.getX() < 1157 || lip.getX() > 1162 || lip.getZ() < 54 || lip.getZ() > 57
                || lip.getY() < 185 || lip.getY() > 190) throw new IllegalArgumentException("Invalid Spine lip");
    }

    // Column offsets from the lip. The upstream run follows the provider bed
    // south and the plunge pool widens away from the face.
    Map<BlockPos, Integer> surface() {
        var columns = new LinkedHashMap<BlockPos, Integer>();
        for (int z = -10; z <= 0; z++) columns.put(lip.offset(0, 0, z), 1);
        columns.put(lip.south(), 1);
        for (int z = 1; z <= 5; z++) {
            int width = z == 5 || z == 1 ? 1 : 2;
            for (int x = -width; x <= width; x++) {
                if (z == 1 && x == 0) continue;
                columns.put(lip.offset(x, -4, z), Math.abs(x) < 2 && z < 5 ? 2 : 1);
            }
        }
        return columns;
    }

    Map<BlockPos, Boolean> water() {
        var result = new LinkedHashMap<BlockPos, Boolean>();
        surface().forEach((p, depth) -> {
            for (int i = 0; i < depth; i++) result.put(p.below(i), false);
        });
        for (int i = 0; i < 4; i++) result.put(lip.south().below(i), true);
        result.put(lip.south().below(4), false);
        result.put(lip.south().below(5), false);
        return result;
    }

    private Map<BlockPos, BlockState> plan(SkyforgeClusterWaterSurvey survey,
            SkyforgeClusterWaterSurvey.Terrain terrain) {
        var edits = new LinkedHashMap<BlockPos, BlockState>();
        var cells = water();
        int previous = Integer.MIN_VALUE;
        for (var entry : surface().entrySet()) {
            var p = entry.getKey();
            int x = p.getX(), z = p.getZ(), top = survey.top(x, z);
            int depth = survey.depth(x, z);
            if (z <= lip.getZ() + 1 && x == lip.getX()) {
                int level = survey.nativeTop(x, z) + depth;
                if (depth <= 0 || (previous != Integer.MIN_VALUE && Math.abs(previous - level) > 1)) return Map.of();
                previous = level;
            }
            int floor = p.getY() - (p.equals(lip.south()) ? 6 : entry.getValue());
            if (top < p.getY() || top - floor > 8 || !terrain.empty(x, top + 1, z)) return Map.of();
            for (int y = floor - 4; y <= top; y++) {
                if (!terrain.barrier(x, y, z)) return Map.of();
                if (y < floor) continue;
                var q = new BlockPos(x, y, z);
                if (y == floor) {
                    edits.put(q, SkyforgeClusterLakeBed.sediment(survey.sediment(x, z), Blocks.STONE, true)
                            .defaultBlockState());
                } else if (!cells.containsKey(q)) edits.put(q, Blocks.AIR.defaultBlockState());
                else edits.put(q, cells.get(q) ? Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 8)
                        : Blocks.WATER.defaultBlockState());
            }
        }
        for (var p : cells.keySet()) {
            for (var d : Direction.Plane.HORIZONTAL) {
                var q = p.relative(d);
                if (cells.containsKey(q)) continue;
                if (edits.containsKey(q)) {
                    if (edits.get(q).isAir() && !cells.get(p)) return Map.of();
                } else if (!terrain.barrier(q.getX(), q.getY(), q.getZ())) return Map.of();
            }
        }
        return edits;
    }

    static SkyforgeSpineCascade choose(SkyforgeClusterWaterSurvey survey, SkyforgeClusterWaterSurvey.Terrain terrain) {
        for (int z = 57; z >= 54; z--) {
            for (int x = 1162; x >= 1157; x--) {
                int y = survey.top(x, z) - 1;
                if (y < 185 || y > 190) continue;
                var candidate = new SkyforgeSpineCascade(new BlockPos(x, y, z));
                if (!candidate.plan(survey, terrain).isEmpty()) return candidate;
            }
        }
        return null;
    }

    void install(ServerLevel level, SkyforgeClusterWaterSurvey survey, SkyforgeClusterWaterSurvey.Terrain terrain) {
        var edits = plan(survey, terrain);
        if (edits.isEmpty()) throw new IllegalStateException("Spine cascade preflight changed");
        var old = new HashMap<BlockPos, BlockState>();
        try {
            edits.forEach((p, state) -> {
                var before = level.getBlockState(p);
                if (state.equals(before)) return;
                old.put(p, before);
                if (!level.setBlock(p, state, FLAGS)) throw new IllegalStateException("Spine write at " + p);
            });
        } catch (RuntimeException failure) {
            old.forEach((p, state) -> level.setBlock(p, state, FLAGS));
            throw failure;
        }
        surface().forEach((p, depth) -> SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(p))
                .orElseThrow().lowerBank(p.below(p.equals(lip.south()) ? 6 : depth)));
    }

    void verify(ServerLevel level, SkyforgeClusterLake lake) {
        var cells = water();
        for (var p : cells.keySet()) {
            var state = level.getBlockState(p);
            if (!state.is(Blocks.WATER) || state.getValue(LiquidBlock.LEVEL) != (cells.get(p) ? 8 : 0))
                throw new IllegalStateException("Changed Spine water " + p);
            for (var d : Direction.values()) {
                var q = p.relative(d);
                if (cells.containsKey(q)) continue;
                var neighbor = level.getBlockState(q);
                if (!neighbor.getFluidState().isEmpty() || (d != Direction.UP && !cells.get(p)
                        && !neighbor.isCollisionShapeFullBlock(level, q)))
                    throw new IllegalStateException("Spine boundary changed " + q);
            }
        }
        lake.verifyPoolTick(level, lip);
        lake.verifyFallingTick(level, lip.south().below(2));
        lake.verifyPoolTick(level, lip.south().below(4));
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("spineCascadeLip", lip.toShortString(),
                "spineCascadeCells", cells.size(), "spineCascadeTickFenced", true));
    }
}
