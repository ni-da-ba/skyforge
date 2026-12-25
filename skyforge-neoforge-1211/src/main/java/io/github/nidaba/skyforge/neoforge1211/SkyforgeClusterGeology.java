package io.github.nidaba.skyforge.neoforge1211;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ProtoChunk;

/** Detached post-surface rock samples for the natural cluster. No feature placement. */
final class SkyforgeClusterGeology {
    // Explicit inert materials only. Never copy fluids, bedrock, falling blocks or block entities.
    private static final Block[] PALETTE = {null, Blocks.STONE, Blocks.DEEPSLATE,
            Blocks.TUFF, Blocks.GRANITE, Blocks.DIORITE, Blocks.ANDESITE,
            Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE, Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE,
            Blocks.RAW_IRON_BLOCK, Blocks.RAW_COPPER_BLOCK};
    private static final int MINERAL = 7;
    private final int bottom;
    private final byte[] samples;
    int mineralSamples;

    private SkyforgeClusterGeology(int bottom, int height) {
        this.bottom = bottom;
        samples = new byte[height * 256];
    }

    static int index(int x, int y, int z, int shift, int bottom, int length) {
        int layer = y - shift - bottom;
        return layer < 0 || layer >= length / 256 ? -1 : layer * 256 + (z & 15) * 16 + (x & 15);
    }

    private static byte code(Block b) {
        for (byte i = 1; i < PALETTE.length; i++) if (b == PALETTE[i]) return i;
        return 0;
    }

    static boolean mineral(Block b) { return code(b) >= MINERAL; }

    static SkyforgeClusterGeology capture(ProtoChunk chunk, SkyforgeClusterProviderCaveSurvey.Sample cave) {
        var result = new SkyforgeClusterGeology(cave.bottom, (cave.rock.length() + 255) / 256);
        for (int i = cave.rock.nextSetBit(0); i >= 0; i = cave.rock.nextSetBit(i + 1)) {
            int y = cave.bottom + (i >> 8);
            var state = chunk.getSection(chunk.getSectionIndex(y)).getBlockState(i & 15, y & 15, (i >> 4) & 15);
            result.samples[i] = code(state.getBlock());
            if (result.samples[i] >= MINERAL) result.mineralSamples++;
        }
        return result;
    }

    static Block source(SkyforgeClusterGround ground, BlockPos p, int water) {
        if (ground == null || ground.caveSample == null) return null;
        var data = ground.caveSample.geology;
        if (data == null) return null;
        int i = index(p.getX(), p.getY(), p.getZ(), water - ground.sourceWater,
                data.bottom, data.samples.length);
        return i < 0 ? null : PALETTE[data.samples[i]];
    }

    static void verify(ServerLevel level, String label, Set<BlockPos> air) {
        // Reconstruct the same shell from persisted air. No extra generation on reopen.
        var shell = new HashSet<BlockPos>();
        for (var p : air) SkyforgeClusterCave.buffered(p, q -> {
            if (!air.contains(q)) shell.add(q);
            return true;
        });
        int deep = 0, ore = 0, exposed = 0;
        long digest = 0xcbf29ce484222325L;
        String deepAt = "none", oreAt = "none";
        for (var p : shell.stream().sorted().toList()) {
            var chunk = level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
            if (chunk == null) throw new IllegalStateException("Missing geology chunk " + p);
            int id = code(chunk.getBlockState(p).getBlock());
            digest = ((digest ^ p.asLong()) * 0x100000001b3L ^ id) * 0x100000001b3L;
            if (id == 2) deep++;
            if (id >= MINERAL) ore++;
            if (id != 2 && id < MINERAL) continue;
            for (var d : Direction.values()) {
                var q = p.relative(d);
                if (!air.contains(q)) continue;
                if (id == 2 && deepAt.equals("none")) deepAt = q.toShortString();
                if (id >= MINERAL) {
                    exposed++;
                    if (oreAt.equals("none")) oreAt = q.toShortString();
                }
                break;
            }
        }
        String prefix = label + "Geology";
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(prefix + "Hash", Long.toUnsignedString(digest),
                prefix + "Deep", deep, prefix + "DeepAt", deepAt, prefix + "Minerals", ore,
                prefix + "Exposed", exposed, prefix + "OreAt", oreAt));
    }
}
