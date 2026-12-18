package io.github.nidaba.skyforge.neoforge1211;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/** Fresh alpha server only. Match source, pre-cut projection and final surface by world column. */
final class SkyforgeWaterOverlap {
    record Source(int depth, byte biome, int postDepth, int nativeY, int composedY, int formedY,
            boolean nativeDirt, boolean rim, boolean projectedDirt) {}
    private record Point(int x, int z) {
        Point offset(int dx, int dz) { return new Point(x + dx, z + dz); }
    }
    private record Cell(Source source, boolean dirt, boolean water) {}
    private final Map<Point, Cell> cells = new HashMap<>();

    void sample(LevelChunk chunk, SkyforgeSurfaceComparison tile) {
        if (tile == null) throw new IllegalStateException("Missing alpha surface trace");
        var pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 256; i++) {
            var source = tile.sources[i];
            if (source == null) continue;
            int x = chunk.getPos().getMinBlockX() + (i & 15);
            int z = chunk.getPos().getMinBlockZ() + (i >> 4);
            int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            var state = chunk.getBlockState(pos.set(x, y, z));
            add(x, z, source, state.is(Blocks.DIRT), state.getFluidState().is(FluidTags.WATER));
        }
    }

    void add(int x, int z, Source source, boolean dirt, boolean water) {
        if (source.depth < 0 || source.biome < 0 || (dirt && water)
                || cells.putIfAbsent(new Point(x, z), new Cell(source, dirt, water)) != null) {
            throw new IllegalStateException("Invalid water comparison at " + x + "," + z);
        }
    }

    private static void count(Map<String, Integer> counts, String name) {
        counts.merge(name, 1, Integer::sum);
    }

    Map<String, Integer> report(String prefix) {
        var counts = new HashMap<String, Integer>();
        var pending = new HashSet<Point>();
        cells.forEach((p, cell) -> {
            var s = cell.source;
            boolean wet = s.depth > 0;
            String group = wet ? "Wet" : "Dry";
            count(counts, group);
            if (s.formedY < s.composedY) count(counts, group + "Cut");
            if (wet) {
                // Count each undirected bed edge once. A gentle step alone
                // does not establish a complete downhill route to a safe outlet.
                for (int axis = 0; axis < 2; axis++) {
                    var other = cells.get(p.offset(axis, 1 - axis));
                    if (other == null || other.source.depth == 0) continue;
                    var t = other.source;
                    if (Math.abs(s.nativeY + s.depth - t.nativeY - t.depth) > 1) continue;
                    count(counts, "WetEdges");
                    if (Math.abs(s.composedY - t.composedY) > 2) count(counts, "SteepBefore");
                    if (Math.abs(s.formedY - t.formedY) > 2) count(counts, "SteepAfter");
                }
            }
            if (cell.water) count(counts, group + "Water");
            if (wet != (s.postDepth > 0)) count(counts, "WetChanged");
            if (s.projectedDirt) count(counts, group + "ProjectedDirt");
            if (cell.dirt) {
                pending.add(p);
                count(counts, group + "Dirt");
                count(counts, !s.projectedDirt ? "LaterDirt" : s.rim ? "RimDirt"
                        : s.nativeDirt ? "InheritedDirt" : "FallbackDirt");
                if (wet) count(counts, s.biome == 1 ? "RiverDirt" : s.biome == 2 ? "OceanDirt" : "OtherWetDirt");
            }
            if (wet) count(counts, s.biome == 1 ? "River" : s.biome == 2 ? "Ocean" : "OtherWet");
            // Same eight neighbors at each stage. Skip incomplete rings at the island edge.
            int nativeSum = 0, composedSum = 0, formedSum = 0;
            for (int dx = -8; dx <= 8; dx += 8) {
                for (int dz = -8; dz <= 8; dz += 8) {
                    if (dx == 0 && dz == 0) continue;
                    var neighbor = cells.get(p.offset(dx, dz));
                    if (neighbor == null) return;
                    nativeSum += neighbor.source.nativeY;
                    composedSum += neighbor.source.composedY;
                    formedSum += neighbor.source.formedY;
                }
            }
            count(counts, group + "Ring");
            if (nativeSum >= 8 * (s.nativeY + 1)) {
                count(counts, group + "Low");
                if (composedSum >= 8 * (s.composedY + 1)) count(counts, group + "Kept");
                if (formedSum >= 8 * (s.formedY + 1)) count(counts, group + "KeptAfterCut");
            }
            if (formedSum >= 8 * (s.formedY + 1)) count(counts, group + "FormedLow");
        });
        int largest = 0, largestWet = 0;
        var queue = new ArrayDeque<Point>();
        for (var seed : cells.keySet()) {
            if (!pending.remove(seed)) continue;
            queue.add(seed);
            int size = 0, wet = 0;
            while (!queue.isEmpty()) {
                var p = queue.remove();
                size++;
                if (cells.get(p).source.depth > 0) wet++;
                for (var q : java.util.List.of(p.offset(-1, 0), p.offset(1, 0), p.offset(0, -1), p.offset(0, 1))) {
                    if (pending.remove(q)) queue.add(q);
                }
            }
            if (size > largest || (size == largest && wet > largestWet)) {
                largest = size;
                largestWet = wet;
            }
            if (size >= 64) {
                counts.merge("LargeDirt", size, Integer::sum);
                counts.merge("LargeWetDirt", wet, Integer::sum);
            }
        }
        counts.put("Largest", largest);
        counts.put("LargestWet", largestWet);
        counts.put("Samples", cells.size());
        var result = new HashMap<String, Integer>();
        counts.forEach((key, value) -> result.put(prefix + key, value));
        return result;
    }
}
