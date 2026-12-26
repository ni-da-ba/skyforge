package io.github.nidaba.skyforge.neoforge1211;

import it.unimi.dsi.fastutil.shorts.ShortOpenHashSet;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** OreFeature preflights each candidate before writing directly to the palette.
 * Snapshot once and publish only real differences after the population scope closes. */
final class SkyforgeClusterGeologySync implements AutoCloseable {
    private static final ThreadLocal<SkyforgeClusterGeologySync> ACTIVE = new ThreadLocal<>();
    private final ServerLevel level;
    private final Map<Long, LevelChunk> chunks = new HashMap<>();
    private final Map<BlockPos, BlockState> before = new HashMap<>();

    SkyforgeClusterGeologySync(ServerLevel level) {
        if (ACTIVE.get() != null) throw new IllegalStateException("Nested ore synchronization");
        this.level = level;
        ACTIVE.set(this);
    }

    static void candidate(BlockPos p) {
        var sync = ACTIVE.get();
        if (sync == null || sync.before.containsKey(p)) return;
        var chunk = sync.chunks.computeIfAbsent(ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4),
                key -> sync.level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key)));
        if (chunk == null) throw new IllegalStateException("Missing ore target " + p);
        // Avoid virtualized LevelChunk reads while the feature is active.
        sync.before.put(p.immutable(), chunk.getSection(chunk.getSectionIndex(p.getY()))
                .getBlockState(p.getX() & 15, p.getY() & 15, p.getZ() & 15));
    }

    static void include(Map<SectionPos, ShortOpenHashSet> sections, BlockPos p) {
        sections.computeIfAbsent(SectionPos.of(p), unused -> new ShortOpenHashSet())
                .add(SectionPos.sectionRelativePos(p));
    }

    @Override
    public void close() {
        ACTIVE.remove();
        var sections = new HashMap<SectionPos, ShortOpenHashSet>();
        before.forEach((p, state) -> {
            var chunk = chunks.get(ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4));
            if (!chunk.getBlockState(p).equals(state)) include(sections, p);
        });
        for (var entry : sections.entrySet()) {
            var section = entry.getKey();
            var pos = section.chunk();
            var chunk = chunks.get(pos.toLong());
            chunk.setUnsaved(true);
            var players = level.getChunkSource().chunkMap.getPlayers(pos, false);
            boolean audit = SkyforgeAutomatedAcceptanceHarness.serverMode();
            if (!audit && players.isEmpty()) continue;
            var packet = new ClientboundSectionBlocksUpdatePacket(section, entry.getValue(),
                    chunk.getSection(chunk.getSectionIndexFromSectionY(section.y())));
            if (audit) {
                var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(pos).orElseThrow();
                packet.runUpdates((p, state) -> {
                    if (!before.containsKey(p) || before.get(p).equals(state) || !chunk.getBlockState(p).equals(state))
                        throw new IllegalStateException("Stale geology update at " + p);
                    if (SkyforgeClusterGeology.mineral(state.getBlock())) ground.oreUpdates++;
                    else ground.rockUpdates++;
                });
            }
            for (var player : players) player.connection.send(packet);
        }
    }
}
