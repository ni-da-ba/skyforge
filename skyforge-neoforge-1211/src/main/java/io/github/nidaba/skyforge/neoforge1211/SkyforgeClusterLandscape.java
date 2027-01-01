package io.github.nidaba.skyforge.neoforge1211;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.chunk.LevelChunk;

/** One vertical translation per development island, including the water sheet. */
final class SkyforgeClusterLandscape {
    static boolean expanded() { return Boolean.getBoolean("skyforge.dev.fiveLandscapes"); }

    static boolean transfers(io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId owner) {
        return expanded() || owner.groupIdentifier().equals("sf-imp-1526-spine");
    }

    static final int LIMIT = 65536;
    static final int INTERIOR = 28;

    // Review profiles for the five authored groups. Scale with the smaller of
    // the horizontal and vertical budgets so shallow islands cannot grow spires.
    static int reliefBudget(String group, double radius, double depth) {
        double fraction = switch (group) {
            case "sf-imp-1526-massif-anchor" -> 0.85;
            case "sf-imp-1526-spine" -> 0.80;
            case "sf-imp-1526-basin-satellite" -> 0.50;
            case "sf-imp-1526-tableland" -> 0.36;
            case "sf-imp-1526-lobed" -> 0.60;
            default -> throw new IllegalArgumentException("Unknown landscape group " + group);
        };
        return Math.max(1, (int) Math.round(Math.min(radius * 0.75, depth) * fraction));
    }

    // Keep beds and low banks unchanged. A rational shoulder joins the identity
    // at unit slope, then a linear reach preserves detail across high ridges.
    // The last tenth of the budget is reserved for unusually high source peaks.
    static int scaleRelief(int rise, int budget) {
        double bank = Math.min(8, budget / 3.0);
        if (rise <= bank) return rise;
        double room = budget - bank;
        double x = rise - bank;
        double knee = room * 0.25;
        double slope = Math.min(1, (0.9 * room - knee) / (256 - bank));
        double high = slope * x + (1 - slope) * knee * x / (knee + x);
        double start = 0.9 * room;
        if (high > start) {
            double excess = high - start;
            high = start + excess / (1 + excess / (room - start));
        }
        return (int) Math.round(bank + high);
    }

    private int core, exact, wet, fullDepth, river, columns, scaled, profileMatches;
    private int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
    private final int[] center = new int[33 * 33];
    private final int[] sourceCenter = new int[33 * 33];
    private int peakX, peakZ, peakClearance, peakSource;
    private final int centerX, centerZ;

    SkyforgeClusterLandscape(int ordinal) {
        centerX = SkyforgeClusterSummits.centerX(ordinal);
        centerZ = SkyforgeClusterSummits.centerZ(ordinal);
    }

    Map<String, Integer> summitEvidence(String label, int ordinal, Map<Long, SkyforgeClusterGround> chunks) {
        int count = 0, absoluteChange = 0;
        for (int i = 0; i < center.length; i++) if (center[i] != 0) {
            count++;
            absoluteChange += Math.abs(center[i] - sourceCenter[i]);
        }
        var result = new java.util.HashMap<>(Map.of(label + "CenterSamples", count, label + "CenterHash", java.util.Arrays.hashCode(center),
                label + "CenterAbsoluteChange", absoluteChange, label + "SourceHeight", sourceCenter[544],
                label + "SourceCenterHash", java.util.Arrays.hashCode(sourceCenter),
                label + "PeakX", peakX, label + "PeakZ", peakZ,
                label + "CenterHeight", center[544], label + "PeakOffset",
                Math.max(Math.abs(peakX - centerX), Math.abs(peakZ - centerZ))));
        result.put(label + "CenterX", centerX);
        result.put(label + "CenterZ", centerZ);
        result.put(label + "WaterY", SkyforgeClusterSummits.water(ordinal));
        result.put(label + "PeakClearance", peakClearance);
        result.put(label + "PeakSource", peakSource);
        int changed = 0, samples = 0;
        for (int x = peakX - 16; x <= peakX + 16; x++) for (int z = peakZ - 16; z <= peakZ + 16; z++) {
            var ground = chunks.get(net.minecraft.world.level.ChunkPos.asLong(x >> 4, z >> 4));
            int i = (x & 15) + 16 * (z & 15);
            if (ground == null || ground.comparison == null || ground.comparison.sources[i] == null) continue;
            changed += Math.abs(ground.comparison.formed[i] - ground.comparison.translated[i]);
            samples++;
        }
        result.put(label + "PeakSamples", samples);
        result.put(label + "PeakAbsoluteChange", changed);
        return result;
    }

    void sample(LevelChunk chunk, SkyforgeSurfaceComparison tile) {
        for (int i = 0; i < 256; i++) {
            var s = tile.sources[i];
            if (s == null) continue;
            var floor = new BlockPos(chunk.getPos().getMinBlockX() + (i & 15), s.formedY(),
                    chunk.getPos().getMinBlockZ() + (i >> 4));
            int depth = 0;
            while (floor.getY() + depth + 1 < chunk.getMaxBuildHeight()
                    && chunk.getFluidState(floor.above(depth + 1)).is(FluidTags.WATER)) depth++;
            if (depth > 0) {
                columns++;
                if (s.biome() == 1) river++;
            }
            if (!tile.interior[i]) continue;
            if (SkyforgeClusterSummits.enabled()) {
                int dx = floor.getX() - centerX;
                int dz = floor.getZ() - centerZ;
                if (Math.abs(dx) <= 16 && Math.abs(dz) <= 16
                        && chunk.getBlockState(floor).isCollisionShapeFullBlock(chunk, floor)) {
                    int index = dx + 16 + 33 * (dz + 16);
                    center[index] = floor.getY();
                    sourceCenter[index] = tile.translated[i];
                }
                if (floor.getY() > high || (floor.getY() == high && (floor.getX() < peakX
                        || (floor.getX() == peakX && floor.getZ() < peakZ)))) {
                    peakX = floor.getX();
                    peakZ = floor.getZ();
                    peakClearance = (int) tile.clearance(i);
                    peakSource = tile.translated[i];
                }
            }
            core++;
            low = Math.min(low, s.formedY());
            high = Math.max(high, s.formedY());
            boolean matches = floor.getY() == tile.translated[i]
                    && chunk.getBlockState(floor).isCollisionShapeFullBlock(chunk, floor);
            if (tile.profile[i] != tile.translated[i]) scaled++;
            if (floor.getY() == tile.profile[i]
                    && chunk.getBlockState(floor).isCollisionShapeFullBlock(chunk, floor)) profileMatches++;
            if (matches) exact++;
            if (s.postDepth() > 0) {
                wet++;
                if (matches && depth == s.postDepth()) fullDepth++;
            }
        }
    }

    Map<String, Integer> evidence(String label) {
        return Map.of(label + "Core", core, label + "ExactSurface", exact, label + "CoreWet", wet,
                label + "FullDepth", fullDepth, label + "RiverTagged", river, label + "SheetColumns", columns,
                label + "CoreLow", low, label + "CoreHigh", high,
                label + "Scaled", scaled, label + "ProfileMatches", profileMatches);
    }

    // Top occupied water block. Reserve twelve blocks above the suspension plane for the bed.
    static int waterY(int suspension) { return suspension + 12; }

    static int scaleSurface(int cap, int top, int water, double edge, int minimum, int budget) {
        if (top <= water + 8 || edge <= 1) return top;
        int scaled = water + scaleRelief(top - water, budget);
        // Never remove the existing shell or cut under the authored rim.
        int guard = Math.min(top, minimum + 5);
        if (edge < 10) guard = Math.max(guard, Math.min(cap, top));
        return Math.max(guard, scaled);
    }

    // A dry depression or a locally lower aquifer cannot take the entire translated
    // water sheet. Preserve the available depth without flooding a dry neighbor.
    static int summitProfile(int ordinal, int translated, int water, int summitRise) {
        return ordinal < 2 ? translated
                : water + SkyforgeClusterSummits.profile(translated - water, summitRise);
    }

    static int shore(int top, int water, int depth, double edge, int maximum) {
        return expanded() && edge >= 10 ? retainShore(top, water, depth, maximum) : top;
    }

    static int retainShore(int top, int water, int depth, int maximum) {
        return Math.min(maximum, Math.max(top, water - depth));
    }

    static int surface(int cap, int translated, int water, double edge, int minimum, int maximum) {
        // Taper the native bed up to dry land before blending back to the authored rim.
        // A dry collar isolates the interior flood from all exterior low ground.
        double inner = MinecraftNativeSurfaceTopAdapter.providerReliefInfluenceAtFootprintEdge(
                Math.max(0, edge - 12), INTERIOR - 12);
        double outer = MinecraftNativeSurfaceTopAdapter.providerReliefInfluenceAtFootprintEdge(
                Math.max(0, edge - 1), 9);
        double shoulder = Math.max(water + 1, translated);
        double land = shoulder + inner * (translated - shoulder);
        int target = (int) Math.round(cap + outer * (land - cap));
        int lower = Math.min(maximum, minimum + (int) Math.round(5 * outer));
        return Math.clamp(target, lower, maximum);
    }
}
