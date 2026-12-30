package io.github.nidaba.skyforge.neoforge1211;

import com.mojang.authlib.GameProfile;
import io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.ChunkEvent;

/** Acceptance only. Follow a moving server distance source before requesting any destination tickets. */
final class SkyforgeClusterApproach {
    private final ServerLevel level;
    private final SkyIslandWorldVolumeId owner;
    private final Set<Long> footprint;
    private final Set<Long> fresh = ConcurrentHashMap.newKeySet();
    private final net.minecraft.server.level.ServerPlayer player;
    static final String PROBE = System.getenv("SF_CONNECTED_ROUTE");

    static boolean acknowledged(String name) {
        return java.nio.file.Files.isRegularFile(java.nio.file.Path.of(PROBE, name));
    }

    static void signal(String name) {
        System.out.println("Connected route signal " + name);
        try {
            java.nio.file.Files.createFile(java.nio.file.Path.of(PROBE, name));
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Route signal " + name, failure);
        }
    }
    private final int x, z;
    private final long start;
    private final long demandNanos;
    private SectionPos current;
    private long startNanos;
    private int stops, firstCount, peak;
    private ChunkPos landing;

    SkyforgeClusterApproach(ServerLevel level, SkyIslandWorldVolumeId owner, Set<Long> keys, long demandNanos) {
        this.demandNanos = demandNanos;
        this.level = level;
        this.owner = owner;
        footprint = Set.copyOf(keys);
        int ordinal = owner.groupOrdinal();
        x = SkyforgeClusterSummits.centerX(ordinal) >> 4;
        z = SkyforgeClusterSummits.centerZ(ordinal) >> 4;
        for (long key : keys) {
            if (SkyforgeNeoForge1211SurfaceStage.clusterGround(new ChunkPos(key)).isPresent())
                throw new IllegalStateException("Prebuilt approach terrain " + new ChunkPos(key));
        }
        if (PROBE == null) {
            player = new FakePlayer(level, new GameProfile(
                    UUID.fromString("1f53706e-cbde-4c2a-b455-59fc5f3a3673"), "SkyforgeApproach"));
        } else {
            player = level.players().getFirst();
            if (player instanceof FakePlayer) throw new IllegalStateException("Expected connected player");
            player.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
        }
        start = level.getGameTime();
    }

    void loaded(ChunkEvent.Load event) {
        if (event.getLevel() != level) return;
        long key = event.getChunk().getPos().toLong();
        if (footprint.contains(key) && event.isNewChunk()) fresh.add(key);
    }

    private void move() {
        var distance = level.getChunkSource().chunkMap.getDistanceManager();
        if (current != null && PROBE == null) distance.removePlayer(current, player);
        current = SectionPos.of(x - 5 + stops, 22, z);
        if (PROBE != null) {
            player.connection.teleport(current.minBlockX() + 8.5, current.minBlockY() + 1, current.minBlockZ() + 8.5, 0, 70);
            signal("target-" + stops + "-" + current.x() + "-" + z);
            return;
        }
        player.setPosRaw(current.minBlockX() + 8.5, current.minBlockY() + 1, current.minBlockZ() + 8.5);
        distance.addPlayer(current, player);
    }

    boolean advance() {
        if (current == null) {
            if (startNanos == 0) startNanos = System.nanoTime();
            if (PROBE != null) {
                if (landing == null) {
                    landing = new ChunkPos(x - 5, z);
                    signal("landing");
                    SkyforgeAutomatedAcceptanceHarness.requestArrival(level, landing);
                    return false;
                }
                if (level.getChunkSource().getChunkNow(landing.x, landing.z) == null) return false;
                SkyforgeAutomatedAcceptanceHarness.record(Map.of("connectedLandingUs", (System.nanoTime() - startNanos) / 1000));
            }
            move();
            return false;
        }
        long elapsed = level.getGameTime() - start;
        if (elapsed > 1200) throw new IllegalStateException("Approach stalled at " + current);
        var source = level.getChunkSource();
        var chunk = source.getChunkNow(current.x(), current.z());
        if (chunk == null) return false;
        if (PROBE != null && !acknowledged("received-" + stops)) return false;
        if (landing != null) {
            SkyforgeAutomatedAcceptanceHarness.releaseArrival(level, landing);
            landing = null;
        }
        int loaded = 0;
        for (long key : footprint)
            if (source.getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key)) != null) loaded++;
        peak = Math.max(peak, loaded);
        if (stops++ == 0) {
            firstCount = loaded;
            SkyforgeAutomatedAcceptanceHarness.record(Map.of("approachDemandToFirstUs",
                    (System.nanoTime() - demandNanos) / 1000));
        }
        if (current.x() != x) {
            move();
            return false;
        }
        var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(chunk.getPos()).orElseThrow();
        if (!fresh.contains(chunk.getPos().toLong()) || !ground.belongsTo(owner)
                || ground.geology == null || ground.geology.sampled() == 0 || peak >= footprint.size())
            throw new IllegalStateException("Expected fresh partial terrain with provider geology at " + current);
        int solids = 0;
        for (var section : chunk.getSections()) {
            if (section.hasOnlyAir()) continue;
            for (int i = 0; i < 4096; i++)
                if (!section.getBlockState(i & 15, i >> 8, (i >> 4) & 15).isAir()) solids++;
        }
        if (solids == 0) throw new IllegalStateException("Empty approach center");
        for (var p : ground.earlyAir.keySet())
            if (!chunk.getBlockState(p).is(net.minecraft.world.level.block.Blocks.CAVE_AIR))
                throw new IllegalStateException("Lost early passage at " + p);
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("approachEarlyAir", ground.earlyAir.size()));
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("approachStops", stops, "approachTicks", elapsed,
                "approachMillis", (System.nanoTime() - startNanos) / 1_000_000L, "approachFirst", firstCount,
                "approachPeak", peak, "approachFootprint", footprint.size(), "approachFresh", fresh.size(),
                "approachCenterBlocks", solids, "approachGeologySamples", ground.geology.sampled(),
                "approachWaterResolved", SkyforgeClusterLake.data(level).resolved("member" + owner.groupOrdinal())));
        if (PROBE == null) source.chunkMap.getDistanceManager().removePlayer(current, player);
        else {
            SkyforgeAutomatedAcceptanceHarness.record(Map.of("connectedStops", stops));
            signal("complete");
        }
        return true;
    }
}
