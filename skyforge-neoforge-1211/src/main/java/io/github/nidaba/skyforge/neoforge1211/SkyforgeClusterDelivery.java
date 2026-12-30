package io.github.nidaba.skyforge.neoforge1211;

import static io.github.nidaba.skyforge.neoforge1211.SkyforgeClusterApproach.acknowledged;
import static io.github.nidaba.skyforge.neoforge1211.SkyforgeClusterApproach.signal;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Acceptance only. Stay over the early center through population, then visit two finished habitats. */
final class SkyforgeClusterDelivery {
    static final int STOPS = 3;
    static final int CHUNKS = 9 + 2;
    private final ChunkPos[] targets = new ChunkPos[STOPS];
    private final long start;
    private int stop;
    private boolean waiting;
    private long arrival;

    SkyforgeClusterDelivery(ServerLevel level, Set<Long> keys) {
        start = level.getGameTime();
        targets[0] = new ChunkPos(SkyforgeClusterSummits.centerX(7) >> 4, SkyforgeClusterSummits.centerZ(7) >> 4);
        if (!targets[0].equals(level.players().getFirst().chunkPosition()))
            throw new IllegalStateException("Left the center before population");
        var ordered = keys.stream().sorted().toList();
        for (int target = 1; target < STOPS; target++) {
            boolean wet = target == 1;
            for (long key : ordered) {
                var pos = new ChunkPos(key);
                if (Math.max(Math.abs(pos.x - targets[0].x), Math.abs(pos.z - targets[0].z)) <= 2 || pos.equals(targets[1])) continue;
                var chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
                if (chunk == null) continue;
                for (var section : chunk.getSections()) {
                    if (section.hasOnlyAir() || !section.maybeHas(s -> wet ? s.is(Blocks.SEAGRASS) : s.is(BlockTags.LOGS))) continue;
                    var sample = sample(level, pos, 0);
                    if (wet ? sample.water > 0 && sample.grass > 0 : sample.logs > 0) {
                        targets[wet ? 1 : 2] = pos;
                        break;
                    }
                }
                if (targets[target] != null) break;
            }
            if (targets[target] == null) throw new IllegalStateException("Missing habitat " + target);
        }
    }

    boolean advance(ServerLevel level) {
        if (level.getGameTime() - start > 900 && stop < STOPS)
            throw new IllegalStateException("Delivery stalled at " + targets[stop]);
        if (stop == STOPS) return level.players().isEmpty();
        if (waiting) {
            if (!acknowledged("matched-" + stop)) return false;
            waiting = false;
            if (++stop == STOPS) {
                SkyforgeAutomatedAcceptanceHarness.record(Map.of("connectedFinishedChunks", CHUNKS,
                        "connectedVerificationTicks", level.getGameTime() - start));
                signal("verified");
                return false;
            }
        }
        var pos = targets[stop];
        if (stop != 0 && arrival == 0) {
            System.out.println("Connected route signal before travel " + pos + " " + sample(level, pos, 0));
            level.players().getFirst().connection.teleport(pos.getMiddleBlockX() + .5, 353, pos.getMiddleBlockZ() + .5, 0, 70);
            arrival = level.getGameTime();
            return false;
        }
        // Entering simulation range can run scheduled block ticks before chunk delivery.
        if (stop != 0 && level.getGameTime() - arrival < 40) return false;
        arrival = 0;
        var sample = java.util.Objects.requireNonNull(sample(level, pos, stop == 0 ? 1 : 0));
        if (stop == 1 && (sample.water == 0 || sample.grass == 0) || stop == 2 && sample.logs == 0)
            throw new IllegalStateException("Habitat lost on arrival " + pos);
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("connectedSample" + stop, pos + " " + sample));
        signal("expected-" + stop + "-" + sample.signature());
        signal("finished-" + stop + "-" + pos.x + "-" + pos.z);
        waiting = true;
        return false;
    }

    static boolean receive(Level level, ChunkPos pos, int stop) {
        if (!acknowledged("finished-" + stop + "-" + pos.x + "-" + pos.z)) return false;
        var sample = sample(level, pos, stop == 0 ? 1 : 0);
        if (sample == null) return false;
        if (!acknowledged("expected-" + stop + "-" + sample.signature())) {
            if (level.getGameTime() % 40 == 0) System.out.println("Connected route signal pending " + pos + " " + sample);
            return false;
        }
        signal("matched-" + stop);
        return true;
    }

    private record Sample(long blocks, long biomes, int water, int grass, int logs) {
        String signature() { return blocks + "-" + biomes + "-" + water + "-" + grass + "-" + logs; }
    }

    // Compare registry identities across JVMs. Ignore transient state properties and normalize air variants.
    private static Sample sample(Level level, ChunkPos pos, int radius) {
        long blocks = 1, biomes = 1;
        int water = 0, grass = 0, logs = 0;
        var ids = new IdentityHashMap<Block, Integer>();
        for (int x = pos.x - radius; x <= pos.x + radius; x++) {
            for (int z = pos.z - radius; z <= pos.z + radius; z++) {
                if (!(level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) instanceof LevelChunk chunk))
                    return null;
                int index = 0;
                for (var section : chunk.getSections()) {
                    blocks = (blocks ^ ++index) * 0x100000001b3L;
                    for (int i = 0; i < 64; i++) {
                        var biome = section.getNoiseBiome(i & 3, i >> 4, (i >> 2) & 3);
                        biomes = (biomes ^ biome.unwrapKey().orElseThrow().location().hashCode()) * 0x100000001b3L;
                    }
                    if (section.hasOnlyAir()) continue;
                    for (int i = 0; i < 4096; i++) {
                        var state = section.getBlockState(i & 15, i >> 8, (i >> 4) & 15);
                        if (state.isAir()) continue;
                        int id = ids.computeIfAbsent(state.getBlock(), b -> BuiltInRegistries.BLOCK.getKey(b).hashCode());
                        blocks = ((blocks ^ i) * 0x100000001b3L ^ id) * 0x100000001b3L;
                        if (state.is(Blocks.WATER)) water++;
                        if (state.is(Blocks.SEAGRASS)) grass++;
                        if (state.is(BlockTags.LOGS)) logs++;
                    }
                }
            }
        }
        return new Sample(blocks, biomes, water, grass, logs);
    }
}
