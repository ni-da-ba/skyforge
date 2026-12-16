package io.github.nidaba.skyforge.neoforge1211;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Reproject native valley shoulders relative to each graded reach. Never raise a bank. */
final class SkyforgeClusterValley {
    private record Profile(double weight, double target, int guard) {
        Profile plus(Profile b) {
            return new Profile(weight + b.weight, target + b.target, Math.max(guard, b.guard));
        }
    }

    static int target(int top, int water, int nativeRise, double distance) {
        if (distance >= 9 || top <= water || distance < 1) return top;
        // Preserve the dry margin even where the original water body was wider.
        double rise = Math.max(nativeRise, 0.42 * distance);
        double fade = (9 - distance) / 8;
        double blend = fade * fade * (3 - 2 * fade);
        int cut = (int) Math.round(Math.max(0, Math.min(4, top - water - rise)) * blend);
        return Math.max(water + 1, top - cut);
    }

    static Map<BlockPos, SkyforgeClusterGround> plan(ServerLevel level, Set<BlockPos> water,
            SkyforgeClusterWaterSurvey survey, SkyforgeClusterWaterSurvey.Terrain terrain,
            Map<BlockPos, BlockState> edits, int lakeY) {
        var banks = new HashMap<BlockPos, SkyforgeClusterGround>();
        var profiles = new HashMap<BlockPos, Profile>();
        var excluded = new java.util.HashSet<Long>();
        for (var p : edits.keySet()) excluded.add(BlockPos.asLong(p.getX(), 0, p.getZ()));
        for (var p : water.stream().sorted().toList()) {
            int x = p.getX(), z = p.getZ();
            int depth = survey.depth(x, z);
            int bed = survey.nativeTop(x, z);
            if (depth == 0 || bed == Integer.MIN_VALUE || water.contains(p.above())) continue;
            int datum = bed + depth;
            for (int dx = -8; dx <= 8; dx++) {
                for (int dz = -8; dz <= 8; dz++) {
                    int r2 = dx * dx + dz * dz;
                    if (r2 == 0 || r2 >= 81 || excluded.contains(BlockPos.asLong(x + dx, 0, z + dz))) continue;
                    int top = survey.top(x + dx, z + dz);
                    int nativeTop = survey.nativeTop(x + dx, z + dz);
                    if (top <= lakeY + 1 || nativeTop == Integer.MIN_VALUE) continue;
                    var q = new BlockPos(x + dx, top, z + dz);
                    int aim = target(top, p.getY(), nativeTop - datum, Math.sqrt(r2));
                    double weight = 1.0 / (r2 * r2);
                    profiles.merge(q, new Profile(weight, weight * aim, r2 <= 2 ? p.getY() + 1 : lakeY + 1),
                            Profile::plus);
                }
            }
        }
        int wet = 0, dry = 0, cuts = 0;
        for (var entry : profiles.entrySet()) {
            var p = entry.getKey();
            var profile = entry.getValue();
            int y = Math.max(profile.guard, (int) Math.round(profile.target / profile.weight));
            int x = p.getX(), z = p.getZ();
            if (y >= p.getY() || !terrain.empty(x, p.getY() + 1, z)) continue;
            // Keep three intact layers and require continuous owned ground around
            // the new cap. Never expose a cavity or cut into an unsurveyed edge.
            if (!safe(terrain, p, y)) continue;
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(p)).orElseThrow();
            var cap = level.getBlockState(p);
            if (!cap.is(Blocks.GRASS_BLOCK) && !cap.is(Blocks.DIRT) && !cap.is(Blocks.COARSE_DIRT)
                    && !cap.is(Blocks.STONE)) continue;
            var floor = new BlockPos(x, y, z);
            for (int h = y + 1; h <= p.getY(); h++) edits.put(new BlockPos(x, h, z), Blocks.AIR.defaultBlockState());
            if (survey.depth(x, z) > 0) {
                wet++;
                cap = SkyforgeClusterLakeBed.sediment(survey.sediment(x, z),
                        Blocks.COARSE_DIRT, true).defaultBlockState();
            } else {
                dry++;
            }
            edits.put(floor, cap);
            if (cap.is(Blocks.GRASS_BLOCK)) edits.put(floor.below(), Blocks.DIRT.defaultBlockState());
            banks.put(floor, ground);
            cuts += p.getY() - y;
        }
        if (!profiles.isEmpty()) SkyforgeAutomatedAcceptanceHarness.record(Map.of(
                "valleyNativeWet", wet, "valleyNativeDry", dry, "valleyCuts", cuts));
        return banks;
    }

    static boolean safe(SkyforgeClusterWaterSurvey.Terrain terrain, BlockPos top, int floor) {
        int x = top.getX(), z = top.getZ();
        for (int h = floor - 2; h <= top.getY(); h++) {
            if (!terrain.barrier(x, h, z)) return false;
        }
        for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            var q = top.relative(d);
            if (!terrain.barrier(q.getX(), floor - 2, q.getZ())) return false;
        }
        return true;
    }

    static void verify(ServerLevel level, Set<BlockPos> banks, String prefix) {
        long digest = 0xcbf29ce484222325L;
        for (var p : banks.stream().sorted().toList()) {
            for (int i = 0; i < 3; i++) {
                var q = p.below(i);
                var state = level.getBlockState(q);
                if (!state.getFluidState().isEmpty() || !state.isCollisionShapeFullBlock(level, q)) {
                    throw new IllegalStateException("Lost valley support at " + q);
                }
            }
            digest = (digest ^ p.asLong()) * 0x100000001b3L;
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(prefix + "ValleyColumns", banks.size(),
                prefix + "ValleyDigest", Long.toUnsignedString(digest)));
    }
}
