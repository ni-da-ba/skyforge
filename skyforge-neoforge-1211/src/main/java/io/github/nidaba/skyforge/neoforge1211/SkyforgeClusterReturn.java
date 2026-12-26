package io.github.nidaba.skyforge.neoforge1211;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.event.level.ChunkEvent;

/** Server acceptance only. Observe real unload events without retaining chunks or forcing a save. */
final class SkyforgeClusterReturn {
    private final ServerLevel level;
    private final List<Long> tickets;
    private final List<Long> columns;
    private final Set<Long> owned;
    private final Set<Long> unloaded = ConcurrentHashMap.newKeySet();
    private final Set<Long> loaded = ConcurrentHashMap.newKeySet();
    private final Map<Long, Long> before = new HashMap<>();
    private enum Phase { CAPTURE, DEPART, RETURN, COMPARE, DONE }
    private volatile Phase phase = Phase.CAPTURE;
    private int cursor;
    private long departure, arrival, returned;

    SkyforgeClusterReturn(ServerLevel level, Set<Long> tickets, Set<Long> owned) {
        if (owned.isEmpty() || !tickets.containsAll(owned)) throw new IllegalArgumentException("Missing arrival tickets");
        this.level = level;
        this.tickets = List.copyOf(tickets).reversed();
        this.owned = Set.copyOf(owned);
        this.columns = List.copyOf(owned);
    }

    void unloaded(ChunkEvent.Unload event) {
        if (phase != Phase.DEPART || event.getLevel() != level) return;
        long key = event.getChunk().getPos().toLong();
        if (owned.contains(key)) unloaded.add(key);
    }

    void loaded(ChunkEvent.Load event) {
        if (event.getLevel() != level || phase == Phase.CAPTURE || phase == Phase.DONE) return;
        long key = event.getChunk().getPos().toLong();
        if (!owned.contains(key)) return;
        if (phase != Phase.RETURN || event.isNewChunk() || !loaded.add(key))
            throw new IllegalStateException("Unexpected eastern load " + event.getChunk().getPos() + " during " + phase);
    }

    boolean advance() {
        long now = level.getGameTime();
        if (phase == Phase.CAPTURE || phase == Phase.COMPARE) {
            int end = Math.min(cursor + 8, columns.size());
            while (cursor < end) {
                long key = columns.get(cursor++);
                var chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
                if (chunk == null) throw new IllegalStateException("Missing return specimen " + new ChunkPos(key));
                long hash = fingerprint(chunk);
                if (phase == Phase.CAPTURE) before.put(key, hash);
                else if (before.get(key) != hash)
                    throw new IllegalStateException("Blocks or biomes changed on return " + chunk.getPos());
            }
            if (cursor < columns.size()) return false;
            cursor = 0;
            if (phase == Phase.COMPARE) {
                phase = Phase.DONE;
                SkyforgeAutomatedAcceptanceHarness.record(Map.of("travelTickets", tickets.size(),
                        "travelChunks", owned.size(), "travelUnloaded", unloaded.size(), "travelRestored", loaded.size(),
                        "travelUnloadTicks", arrival - departure, "travelReturnTicks", returned - arrival,
                        "travelMatched", before.size()));
                return true;
            }
            phase = Phase.DEPART;
            departure = now;
            for (long key : tickets) SkyforgeAutomatedAcceptanceHarness.releaseArrival(level, new ChunkPos(key));
            return false;
        }
        if (phase == Phase.DEPART) {
            if (now - departure > 1200)
                throw new IllegalStateException("Eastern unload stalled " + unloaded.size() + "/" + owned.size());
            if (unloaded.size() != owned.size()) return false;
            for (long key : tickets)
                if (level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key)) != null) return false;
            MinecraftNativeSurfaceSnapshot.auditCaches("travelAway");
            phase = Phase.RETURN;
            arrival = now;
            return false;
        }
        if (phase == Phase.RETURN) {
            int end = Math.min(cursor + 8, tickets.size());
            while (cursor < end) SkyforgeAutomatedAcceptanceHarness.requestArrival(level, new ChunkPos(tickets.get(cursor++)));
            if (cursor < tickets.size() || loaded.size() != owned.size()) return false;
            for (long key : tickets)
                if (level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key)) == null) return false;
            returned = now;
            cursor = 0;
            phase = Phase.COMPARE;
        }
        return phase == Phase.DONE;
    }

    // Block state IDs are compared only within this JVM. Include all sections, including empty sky biomes.
    private static long fingerprint(LevelChunk chunk) {
        long hash = 0xcbf29ce484222325L;
        for (var section : chunk.getSections()) {
            for (int i = 0; i < 64; i++) {
                var biome = section.getNoiseBiome(i & 3, i >> 4, (i >> 2) & 3);
                hash = (hash ^ biome.unwrapKey().orElseThrow().location().hashCode()) * 0x100000001b3L;
            }
            if (!section.hasOnlyAir()) for (int i = 0; i < 4096; i++)
                hash = (hash ^ Block.getId(section.getBlockState(i & 15, i >> 8, (i >> 4) & 15))) * 0x100000001b3L;
        }
        return hash;
    }
}
