package io.github.nidaba.skyforge.neoforge1211;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.level.ChunkPos;

/** Detached, single-datum landscape selection. Never authorizes writes. */
final class SkyforgeClusterWaterPlan {
    private static final int MISSING = Integer.MIN_VALUE;
    private record Tile(int[] top, int[] depth, int[] bottom, boolean[] clear) {}
    private final Map<Long, Tile> tiles = new HashMap<>();
    private final int datum;

    SkyforgeClusterWaterPlan(int datum) {
        this.datum = datum;
    }

    int size() { return tiles.size(); }
    boolean contains(long key) { return tiles.containsKey(key); }

    void capture(ChunkPos chunk, int minY, SkyforgeClusterWaterSurvey survey, SkyforgeClusterWaterSurvey.Terrain terrain) {
        var tile = new Tile(new int[256], new int[256], new int[256], new boolean[256]);
        Arrays.fill(tile.top, MISSING);
        for (int i = 0; i < 256; i++) {
            int x = chunk.getMinBlockX() + (i & 15);
            int z = chunk.getMinBlockZ() + (i >> 4);
            int top = survey.top(x, z);
            if (top == MISSING) continue;
            tile.top[i] = top;
            tile.depth[i] = survey.depth(x, z);
            // A neighboring bed can only ask for a continuous wall ending at
            // min(top, datum). The bed itself also needs a second solid layer.
            int bottom = Math.min(top, datum) + 1;
            while (bottom > minY && terrain.barrier(x, bottom - 1, z)) bottom--;
            tile.bottom[i] = bottom;
            tile.clear[i] = true;
            for (int y = top + 1; y <= datum; y++) {
                if (!terrain.empty(x, y, z)) {
                    tile.clear[i] = false;
                    break;
                }
            }
        }
        if (tiles.putIfAbsent(chunk.toLong(), tile) != null)
            throw new IllegalStateException("Duplicate water tile " + chunk);
    }

    SkyforgeClusterWaterSurvey.Choice select() {
        var survey = new SkyforgeClusterWaterSurvey();
        tiles.forEach((key, tile) -> {
            var chunk = new ChunkPos(key);
            for (int i = 0; i < 256; i++) {
                if (tile.top[i] != MISSING)
                    survey.add(chunk.getMinBlockX() + (i & 15), chunk.getMinBlockZ() + (i >> 4),
                            tile.top[i], tile.depth[i], null);
            }
        });
        return survey.landscape(datum, new SkyforgeClusterWaterSurvey.Terrain() {
            public boolean barrier(int x, int y, int z) {
                var tile = tiles.get(ChunkPos.asLong(x >> 4, z >> 4));
                int i = (x & 15) + 16 * (z & 15);
                return tile != null && y >= tile.bottom[i] && y <= Math.min(datum, tile.top[i]);
            }

            // Selection rejects a component on any obstruction. Only that
            // predicate survives capture, not an exact occupancy count.
            public boolean empty(int x, int y, int z) {
                var tile = tiles.get(ChunkPos.asLong(x >> 4, z >> 4));
                return tile != null && tile.clear[(x & 15) + 16 * (z & 15)];
            }
        }, true);
    }
}
