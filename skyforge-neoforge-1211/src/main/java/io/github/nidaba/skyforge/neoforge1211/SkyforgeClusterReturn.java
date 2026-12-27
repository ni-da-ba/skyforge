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
    private final Map<Long, Long> leafCheck = new HashMap<>();
    private int settledChunks;
    private final Map<Long, int[][]> nearby = new HashMap<>();
    private enum Phase { CAPTURE, DEPART, PROXIMITY, RETURN, COMPARE, DONE }
    private int releasedGround, releasedPhases;
    private net.neoforged.neoforge.common.util.FakePlayer probe;
    private net.minecraft.core.SectionPos center;
    private long proximityStart;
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

    void released(long key, boolean ground, int phases) {
        if (phase != Phase.DEPART || !owned.contains(key)) return;
        if (ground) releasedGround++;
        releasedPhases += phases;
    }

    void loaded(ChunkEvent.Load event) {
        if (event.getLevel() != level || phase == Phase.CAPTURE || phase == Phase.DONE) return;
        long key = event.getChunk().getPos().toLong();
        if (!owned.contains(key)) return;
        if ((phase != Phase.PROXIMITY && phase != Phase.RETURN) || event.isNewChunk() || !loaded.add(key))
            throw new IllegalStateException("Unexpected eastern load " + event.getChunk().getPos() + " during " + phase);
        if (!(event.getChunk() instanceof LevelChunk chunk) || fingerprint(chunk) != before.get(key))
            throw new IllegalStateException("Saved data differs at load " + event.getChunk().getPos());
        if (Math.abs(chunk.getPos().x - center.x()) <= 5 && Math.abs(chunk.getPos().z - center.z()) <= 5)
            snapshot(chunk);
    }

    boolean advance() {
        long now = level.getGameTime();
        if (phase == Phase.CAPTURE || phase == Phase.COMPARE) {
            int end = Math.min(cursor + 8, columns.size());
            while (cursor < end) {
                long key = columns.get(cursor++);
                var chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
                if (chunk == null) throw new IllegalStateException("Missing return specimen " + new ChunkPos(key));
                if (phase == Phase.COMPARE && SkyforgeNeoForge1211SurfaceStage.clusterGround(chunk.getPos()).isPresent())
                    throw new IllegalStateException("Ground recreated on return " + chunk.getPos());
                long hash = fingerprint(chunk);
                if (phase == Phase.CAPTURE) {
                    before.put(key, hash);
                    leafCheck.put(key, fingerprint(chunk, true));
                } else if (before.get(key) != hash) {
                    var saved = nearby.get(key);
                    if (saved != null) {
                        for (int s = 0; s < saved.length; s++) {
                            var section = chunk.getSection(s);
                            if (saved[s] == null && section.hasOnlyAir()) continue;
                            for (int i = 0; i < 4096; i++) {
                                int old = saved[s] == null ? 0 : saved[s][i];
                                var state = section.getBlockState(i & 15, i >> 8, (i >> 4) & 15);
                                if (old != Block.getId(state) && !(state.is(net.minecraft.world.level.block.Blocks.CHERRY_LEAVES)
                                        && Block.stateById(old).is(net.minecraft.world.level.block.Blocks.CHERRY_LEAVES)))
                                    throw new IllegalStateException("After load at " + chunk.getPos() + " section "
                                            + chunk.getSectionYFromSectionIndex(s) + " index " + i
                                            + " from " + Block.stateById(old) + " to " + state);
                            }
                        }
                    }
                    if (leafCheck.get(key) != fingerprint(chunk, true))
                        throw new IllegalStateException("Unexpected post-load change " + chunk.getPos());
                    settledChunks++;
                }
            }
            if (cursor < columns.size()) return false;
            cursor = 0;
            if (phase == Phase.COMPARE) {
                phase = Phase.DONE;
                SkyforgeAutomatedAcceptanceHarness.record(Map.of("travelTickets", tickets.size(),
                        "travelChunks", owned.size(), "travelUnloaded", unloaded.size(), "travelRestored", loaded.size(),
                        "travelUnloadTicks", proximityStart - departure, "travelReturnTicks", returned - arrival,
                        "travelMatched", before.size(), "travelLeafUpdates", settledChunks));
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
            for (long key : owned)
                if (SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(key)).isPresent())
                    throw new IllegalStateException("Retained departed terrain " + new ChunkPos(key));
            SkyforgeAutomatedAcceptanceHarness.record(Map.of("travelReleasedGround", releasedGround,
                    "travelReleasedPhases", releasedPhases));
            // Use Minecraft's player distance propagation alone before the wider comparison sweep.
            var destination = new ChunkPos(SkyforgeClusterSummits.centerX(6) >> 4,
                    SkyforgeClusterSummits.centerZ(6) >> 4);
            if (!owned.contains(destination.toLong())) throw new IllegalStateException("Outside eastern footprint");
            center = net.minecraft.core.SectionPos.of(destination, SkyforgeClusterSummits.water(6) >> 4);
            probe = new net.neoforged.neoforge.common.util.FakePlayer(level, new com.mojang.authlib.GameProfile(
                    java.util.UUID.fromString("eddf5f5d-1239-4507-886f-e5d2d23170da"), "SkyforgeTravel"));
            probe.setPosRaw(center.minBlockX() + 8.5, center.minBlockY() + 1, center.minBlockZ() + 8.5);
            phase = Phase.PROXIMITY;
            proximityStart = now;
            level.getChunkSource().chunkMap.getDistanceManager().addPlayer(center, probe);
            return false;
        }
        if (phase == Phase.PROXIMITY) {
            if (now - proximityStart > 600) throw new IllegalStateException("Player proximity load timed out");
            var chunk = level.getChunkSource().getChunkNow(center.x(), center.z());
            if (chunk == null) return false;
            long key = chunk.getPos().toLong();
            if (!loaded.contains(key) || fingerprint(chunk) != before.get(key))
                throw new IllegalStateException("Player proximity restoration mismatch at " + center);
            SkyforgeAutomatedAcceptanceHarness.record(Map.of("travelProximityChunks", loaded.size(),
                    "travelProximityTicks", now - proximityStart));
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
            level.getChunkSource().chunkMap.getDistanceManager().removePlayer(center, probe);
            probe = null;
            cursor = 0;
            phase = Phase.COMPARE;
        }
        return phase == Phase.DONE;
    }

    private void snapshot(LevelChunk chunk) {
        var states = new int[chunk.getSections().length][];
        for (int s = 0; s < states.length; s++) {
            var section = chunk.getSection(s);
            if (section.hasOnlyAir()) continue;
            states[s] = new int[4096];
            for (int i = 0; i < 4096; i++)
                states[s][i] = Block.getId(section.getBlockState(i & 15, i >> 8, (i >> 4) & 15));
        }
        nearby.put(chunk.getPos().toLong(), states);
    }

    // Block state IDs are compared only within this JVM. Include all sections, including empty sky biomes.
    private static long fingerprint(LevelChunk chunk) {
        return fingerprint(chunk, false);
    }

    private static long fingerprint(LevelChunk chunk, boolean settling) {
        long hash = 0xcbf29ce484222325L;
        for (var section : chunk.getSections()) {
            for (int i = 0; i < 64; i++) {
                var biome = section.getNoiseBiome(i & 3, i >> 4, (i >> 2) & 3);
                hash = (hash ^ biome.unwrapKey().orElseThrow().location().hashCode()) * 0x100000001b3L;
            }
            if (section.hasOnlyAir()) continue;
            for (int i = 0; i < 4096; i++) {
                var state = section.getBlockState(i & 15, i >> 8, (i >> 4) & 15);
                // Only after exact restoration, allow scheduled cherry leaf distance updates.
                if (settling && state.is(net.minecraft.world.level.block.Blocks.CHERRY_LEAVES))
                    state = state.setValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE, 1);
                hash = (hash ^ Block.getId(state)) * 0x100000001b3L;
            }
        }
        return hash;
    }
}
