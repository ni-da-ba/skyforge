package io.github.nidaba.skyforge.neoforge1211;

import java.util.HashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

/** Server audit only. Count a block once per exposed face category. */
final class SkyforgeClusterExposure {
    private static final Direction[] SIDES = Direction.values();
    private static final String[] TYPES = {"Cave", "Top", "Bottom", "Side"};
    private final ServerLevel level;
    private final SkyforgeClusterLake lake;
    private final String label;
    private final int[][] counts = new int[2][4];
    private final BlockPos[][] witness = new BlockPos[2][4];
    private final int[] rocks = new int[4];
    private long hash = 0xcbf29ce484222325L;

    SkyforgeClusterExposure(ServerLevel level, String label) {
        this.level = level;
        this.label = label;
        lake = SkyforgeClusterLake.data(level);
    }

    void observe(BlockPos p, int id, boolean mineral) {
        if (!mineral) {
            rocks[id - 3]++;
            hash = ((hash ^ p.asLong()) * 0x100000001b3L ^ id) * 0x100000001b3L;
        }
        int group = mineral ? 1 : 0, seen = 0;
        for (var d : SIDES) {
            var q = p.relative(d);
            var chunk = level.getChunkSource().getChunkNow(q.getX() >> 4, q.getZ() >> 4);
            if (chunk == null || !chunk.getBlockState(q).isAir()) continue;
            int type = lake.passageAir(label, q) ? 0 : d == Direction.UP ? 1 : d == Direction.DOWN ? 2 : 3;
            if ((seen & (1 << type)) != 0) continue;
            seen |= 1 << type;
            if (counts[group][type]++ == 0) witness[group][type] = q;
        }
    }

    void record() {
        var fields = new HashMap<String, Object>();
        String prefix = label + "Volume";
        fields.put(prefix + "RockHash", Long.toUnsignedString(hash));
        String[] names = {"Tuff", "Granite", "Diorite", "Andesite"};
        for (int i = 0; i < names.length; i++) fields.put(prefix + names[i], rocks[i]);
        for (int group = 0; group < 2; group++) for (int i = 0; i < TYPES.length; i++) {
            String key = prefix + (group == 0 ? "Rock" : "Ore") + TYPES[i];
            fields.put(key, counts[group][i]);
            if (witness[group][i] != null) fields.put(key + "At", witness[group][i].toShortString());
        }
        SkyforgeAutomatedAcceptanceHarness.record(fields);
    }
}
