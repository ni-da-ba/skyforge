package io.github.nidaba.skyforge.neoforge1211;

import io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/** Fresh natural cluster only. Follow the actual seeded biome zoom across
 * section and chunk boundaries, after every member chunk has been presented. */
final class SkyforgeClusterSurfaceReads {
    static final int HEIGHT = 8;

    private static void visit(ServerLevel level, Set<Long> keys, java.util.function.Consumer<BlockPos> read) {
        var p = new BlockPos.MutableBlockPos();
        for (long key : keys) {
            var chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
            if (chunk == null) throw new IllegalStateException("Missing surface chunk " + key);
            for (int i = 0; i < 256; i++) {
                int x = chunk.getPos().getMinBlockX() + (i & 15);
                int z = chunk.getPos().getMinBlockZ() + (i >> 4);
                int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                if (y < chunk.getMinBuildHeight()) continue;
                var state = chunk.getBlockState(p.set(x, y, z));
                if (!state.is(BlockTags.DIRT) && !state.is(BlockTags.BASE_STONE_OVERWORLD)
                        && !state.is(BlockTags.SAND) && !state.is(net.minecraft.world.level.block.Blocks.GRAVEL)) continue;
                for (int h = 1; h <= HEIGHT && y + h < chunk.getMaxBuildHeight(); h++)
                    read.accept(p.set(x, y + h, z));
            }
        }
    }

    static boolean allowed(ResourceKey<Biome> base, ResourceKey<Biome> actual) {
        return base.equals(actual) || base.equals(Biomes.MEADOW) && actual.equals(Biomes.CHERRY_GROVE)
                || base.equals(Biomes.TAIGA) && (actual.equals(Biomes.BIRCH_FOREST) || actual.equals(Biomes.MEADOW))
                || base.equals(Biomes.BIRCH_FOREST) && actual.equals(Biomes.FLOWER_FOREST);
    }

    // Store only sampled quart coordinates. Resolve ownership, biome and
    // climate against the live chunks together on the publication tick.
    static final class Scan {
        final java.util.List<Long> keys;
        final Set<Long> cells = new java.util.LinkedHashSet<>();
        int next;
        int batches;

        Scan(Set<Long> keys) { this.keys = java.util.List.copyOf(keys); }
    }

    static boolean publish(ServerLevel level, SkyIslandWorldVolumeId owner, Set<Long> keys, ResourceKey<Biome> base,
            Scan staged) {
        for (long key : keys) {
            int cx = ChunkPos.getX(key), cz = ChunkPos.getZ(key);
            for (int x = cx - 1; x <= cx + 1; x++) for (int z = cz - 1; z <= cz + 1; z++)
                if (level.getChunkSource().getChunkNow(x, z) == null) {
                    if (staged != null) {
                        staged.next = 0;
                        staged.cells.clear();
                    }
                    return false;
                }
        }
        var registry = level.registryAccess().registryOrThrow(Registries.BIOME);
        var fallback = registry.getHolderOrThrow(base);
        var target = new BlockPos.MutableBlockPos();
        var zoom = level.getBiomeManager().withDifferentSource((x, y, z) -> {
            target.set(x, y, z);
            return fallback;
        });
        var scan = staged == null ? new Scan(keys) : staged;
        if (scan.next < scan.keys.size()) {
            long begin = System.nanoTime();
            do {
                long key = scan.keys.get(scan.next);
                visit(level, Set.of(key), p -> {
                    zoom.getBiome(p);
                    scan.cells.add(target.asLong());
                });
                scan.next++;
            } while (scan.next < scan.keys.size() && (staged == null || System.nanoTime() - begin < 8_000_000L));
            scan.batches++;
            if (staged != null) return false;
        }
        var changes = new HashMap<LevelChunk, Map<Long, Holder<Biome>>>();
        var climate = SkyforgeClusterBiomeField.varied(base)
                ? SkyforgeClusterLake.data(level).climate(level, owner.groupOrdinal()) : null;
        int[] counts = new int[2];
        scan.cells.forEach(cell -> {
            var quart = BlockPos.of(cell);
            int x = quart.getX(), y = quart.getY(), z = quart.getZ();
            var chunk = level.getChunkSource().getChunkNow(x >> 2, z >> 2);
            if (chunk.isOutsideBuildHeight(y * 4)) return;
            var current = chunk.getNoiseBiome(x, y, z).unwrapKey().orElseThrow();
            if (allowed(base, current)) return;
            if (current.equals(Biomes.DRIPSTONE_CAVES) || current.equals(Biomes.LUSH_CAVES)) counts[0]++;
            var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(chunk.getPos()).orElse(null);
            if (ground != null && !ground.belongsTo(owner)) return;
            if (ground != null && ground.field.servesWater(x, y, z) && current.equals(Biomes.RIVER)) return;
            if (SkyforgePersistentBiomePresentationStage.containsOtherSkyforgeClaim(owner, x, y, z)) return;
            int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x * 4 + 2, z * 4 + 2);
            var land = climate == null || (ground != null && ground.field.servesWater(x, y, z)) ? base
                    : climate.region(base, top, x, z);
            changes.computeIfAbsent(chunk, ignored -> new HashMap<>()).put(cell, registry.getHolderOrThrow(land));
            counts[1]++;
        });
        changes.forEach((chunk, cells) -> replace(level, chunk, cells));
        System.out.println("Surface zoom member" + owner.groupOrdinal() + " cave cells before=" + counts[0]
                + " repaired cells=" + counts[1]);
        return true;
    }

    private static void replace(ServerLevel level, LevelChunk chunk, Map<Long, Holder<Biome>> cells) {
        var sampler = level.getChunkSource().randomState().sampler();
        int x = chunk.getPos().x * 4, z = chunk.getPos().z * 4;
        var sections = new java.util.BitSet();
        for (long cell : cells.keySet()) sections.set(chunk.getSectionIndex(BlockPos.of(cell).getY() * 4));
        sections.stream().forEach(i -> {
            var section = chunk.getSection(i);
            int y = chunk.getSectionYFromSectionIndex(i) * 4;
            section.fillBiomesFromNoise((qx, qy, qz, unused) -> cells.getOrDefault(
                    BlockPos.asLong(qx, qy, qz), section.getNoiseBiome(qx & 3, qy & 3, qz & 3)), sampler, x, y, z);
        });
        chunk.setUnsaved(true);
        var players = level.getChunkSource().chunkMap.getPlayers(chunk.getPos(), false);
        if (players.isEmpty()) return;
        var packet = ClientboundChunksBiomesPacket.forChunks(java.util.List.of(chunk));
        for (var player : players)
            player.connection.send(packet);
    }

    static void audit(ServerLevel level, int ordinal, Set<Long> keys, ResourceKey<Biome> base) {
        int[] counts = new int[4];
        visit(level, keys, p -> {
            var actual = level.getBiome(p).unwrapKey().orElseThrow();
            counts[0]++;
            if (allowed(base, actual)) return;
            if (actual.equals(Biomes.RIVER)) counts[1]++;
            else if (actual.equals(Biomes.DRIPSTONE_CAVES) || actual.equals(Biomes.LUSH_CAVES)) counts[2]++;
            else counts[3]++;
        });
        String prefix = "member" + ordinal + "FieldSurface";
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(prefix + "Reads", counts[0], prefix + "River", counts[1],
                prefix + "Cave", counts[2], prefix + "Foreign", counts[3]));
    }
}
