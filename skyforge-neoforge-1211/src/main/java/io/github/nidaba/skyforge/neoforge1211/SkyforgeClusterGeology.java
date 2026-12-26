package io.github.nidaba.skyforge.neoforge1211;

import java.util.HashSet;
import java.util.BitSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.block.state.BlockState;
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
            Blocks.RAW_IRON_BLOCK, Blocks.RAW_COPPER_BLOCK,
            Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE, Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE,
            Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE, Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE,
            Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE, Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE};
    private static final int MINERAL = 7;
    private final int bottom;
    private final byte[] samples;
    private static final ResourceLocation[] KEYS = java.util.Arrays.stream(PALETTE)
            .map(b -> b == null ? null : BuiltInRegistries.BLOCK.getKey(b)).toArray(ResourceLocation[]::new);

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
    static boolean host(BlockState state) {
        int id = code(state.getBlock());
        return id > 0 && id < MINERAL;
    }

    static SkyforgeClusterGeology capture(ProtoChunk chunk, int minY, int depth) {
        int low = Math.max(minY, chunk.getMinBuildHeight());
        int high = Math.min(minY + depth, chunk.getMaxBuildHeight());
        var result = new SkyforgeClusterGeology(low, high - low);
        for (int y = low; y < high; y++) {
            var section = chunk.getSection(chunk.getSectionIndex(y));
            if (section.hasOnlyAir()) continue;
            int offset = (y - low) * 256;
            for (int i = 0; i < 256; i++)
                result.samples[offset + i] = code(section.getBlockState(i & 15, y & 15, i >> 4).getBlock());
        }
        return result;
    }

    // The cave search must see the host role before material substitution.
    record Hosts(BitSet fromStone, BitSet fromDeep, int eligible, int sampled, BitSet oreHosts) {
        boolean wasStone(int i, BlockState state) {
            if (fromDeep.get(i)) return false;
            return state.is(Blocks.STONE) || (fromStone.get(i) && code(state.getBlock()) != 0);
        }
        int changes() { return fromStone.cardinality() + fromDeep.cardinality(); }
    }

    record Transfer(MinecraftChunkMaterialization terrain, Hosts hosts) {
        Hosts confirm(ChunkAccess chunk, BitSet written) {
            hosts.fromStone.and(written);
            hosts.fromDeep.and(written);
            hosts.oreHosts.and(written);
            if (SkyforgeAutomatedAcceptanceHarness.serverMode()) {
                for (var mask : new BitSet[]{hosts.fromStone, hosts.fromDeep}) {
                    for (int i = mask.nextSetBit(0); i >= 0; i = mask.nextSetBit(i + 1)) {
                        int y = terrain.minimumY() + (i >> 8);
                        var block = chunk.getSection(chunk.getSectionIndex(y))
                                .getBlockState(i & 15, y & 15, (i >> 4) & 15).getBlock();
                        if (!terrain.blockKeyAtLinearIndex(i).equals(BuiltInRegistries.BLOCK.getKey(block)))
                            throw new IllegalStateException("Geology write mismatch " + chunk.getPos() + " index " + i);
                    }
                }
            }
            return hosts;
        }
    }

    // Missing provider rock (a sealed void, fluid or below the source build span)
    // must not expose the old island-relative deep mass at arbitrary elevations.
    static boolean deepFallback(int sourceY, int x, int z) {
        if (sourceY <= 0) return true;
        if (sourceY >= 8) return false;
        long hash = it.unimi.dsi.fastutil.HashCommon.mix(BlockPos.asLong(x, sourceY, z));
        return (hash & 7) >= sourceY;
    }

    Transfer apply(MinecraftChunkMaterialization terrain, BitSet interior, int shift) {
        var oreHosts = new BitSet();
        var stone = new BitSet();
        var deep = new BitSet();
        var keys = terrain.blockKeys();
        // Let the same native formations intersect bare rock on the rim, roof
        // and underside. Direct provider replacement stays interior-only.
        for (int i = 0; i < keys.length; i++) {
            if (SkyforgeMinecraftBlockPalette.STONE.equals(keys[i])
                    || SkyforgeMinecraftBlockPalette.DEEPSLATE.equals(keys[i])) oreHosts.set(i);
        }
        int eligible = 0, sampled = 0;
        for (int column = 0; column < 256; column++) {
            int top = keys.length - 256 + column;
            while (top >= 0 && SkyforgeMinecraftBlockPalette.AIR.equals(keys[top])) top -= 256;
            // The actual projected top can lie below the original mantle.
            for (int i = top - 256 * MinecraftNativeSurfaceSnapshot.SURFACE_STRATA_DEPTH; i >= 0; i -= 256) {
                if (!interior.get(i)) continue;
                boolean wasStone = SkyforgeMinecraftBlockPalette.STONE.equals(keys[i]);
                if (!wasStone && !SkyforgeMinecraftBlockPalette.DEEPSLATE.equals(keys[i])) continue;
                eligible++;
                int source = index(column & 15, terrain.minimumY() + (i >> 8), column >> 4,
                        shift, bottom, samples.length);
                ResourceLocation target;
                if (source < 0 || samples[source] == 0) {
                    if (bottom > 0 || bottom + samples.length / 256 < 8) continue;
                    target = deepFallback(terrain.minimumY() + (i >> 8) - shift,
                            terrain.chunkPos().getMinBlockX() + (column & 15),
                            terrain.chunkPos().getMinBlockZ() + (column >> 4))
                            ? SkyforgeMinecraftBlockPalette.DEEPSLATE : SkyforgeMinecraftBlockPalette.STONE;
                } else {
                    sampled++;
                    target = KEYS[samples[source]];
                    if (samples[source] >= MINERAL) oreHosts.clear(i);
                }
                if (target.equals(keys[i])) continue;
                (wasStone ? stone : deep).set(i);
                keys[i] = target;
            }
        }
        var hosts = new Hosts(stone, deep, eligible, sampled, oreHosts);
        return new Transfer(hosts.changes() == 0 ? terrain : new MinecraftChunkMaterialization(
                terrain.chunkPos(), terrain.minimumY(), terrain.height(), keys, terrain.candidateVolumeReferences()), hosts);
    }

    static void audit(ServerLevel level, String label, Set<Long> keys, boolean reopen) {
        int changes = 0, eligible = 0, sampled = 0, count = 0, chunks = 0;
        int rockUpdates = 0, oreUpdates = 0;
        var kinds = new java.util.TreeMap<String, Integer>();
        int deepOres = 0;
        long hash = 0xcbf29ce484222325L;
        String witness = "none";
        var offsets = new HashSet<Long>();
        var exposure = new SkyforgeClusterExposure(level, label);
        if (!reopen && SkyforgeAutomatedAcceptanceHarness.serverMode())
            SkyforgeClusterShell.audit(level, label, keys);
        for (long key : keys.stream().sorted().toList()) {
            var pos = new ChunkPos(key);
            var chunk = java.util.Objects.requireNonNull(level.getChunkSource().getChunkNow(pos.x, pos.z));
            if (!reopen) {
                var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(pos).orElseThrow();
                rockUpdates += ground.rockUpdates;
                oreUpdates += ground.oreUpdates;
                if (ground.geology != null) {
                    changes += ground.geology.changes();
                    eligible += ground.geology.eligible();
                    sampled += ground.geology.sampled();
                }
            }
            int before = count;
            for (int s = 0; s < chunk.getSections().length; s++) {
                var section = chunk.getSection(s);
                if (section.hasOnlyAir() || !section.maybeHas(state -> code(state.getBlock()) >= 3)) continue;
                for (int i = 0; i < 4096; i++) {
                    var block = section.getBlockState(i & 15, i >> 8, (i >> 4) & 15).getBlock();
                    int id = code(block);
                    if (id < 3) continue;
                    var p = new BlockPos(pos.getMinBlockX() + (i & 15),
                            chunk.getSectionYFromSectionIndex(s) * 16 + (i >> 8), pos.getMinBlockZ() + ((i >> 4) & 15));
                    exposure.observe(p, id, id >= MINERAL);
                    if (id < MINERAL) continue;
                    String material = BuiltInRegistries.BLOCK.getKey(block).getPath();
                    kinds.merge(material, 1, Integer::sum);
                    if (material.startsWith("deepslate_")) deepOres++;
                    count++;
                    offsets.add(p.asLong());
                    hash = ((hash ^ p.asLong()) * 0x100000001b3L ^ code(block)) * 0x100000001b3L;
                    if (count == 1) witness = p.toShortString() + " " + BuiltInRegistries.BLOCK.getKey(block).getPath();
                }
            }
            if (before != count) chunks++;
        }
        exposure.record();
        if (!reopen) SkyforgeAutomatedAcceptanceHarness.record(Map.of(label + "SourceChanges", changes,
                label + "SyncRock", rockUpdates, label + "SyncOre", oreUpdates,
                label + "SourceEligible", eligible, label + "SourceSampled", sampled));
        String prefix = label + "Volume";
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(prefix + "Kinds", kinds.toString(),
                prefix + "DeepOres", deepOres, prefix + "Coal", kinds.getOrDefault("coal_ore", 0)));
        int joins = 0;
        for (long key : offsets) {
            var p = BlockPos.of(key);
            if ((p.getX() & 15) == 15 && offsets.contains(p.east().asLong())) joins++;
            if ((p.getZ() & 15) == 15 && offsets.contains(p.south().asLong())) joins++;
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(prefix + "Minerals", count, prefix + "Chunks", chunks,
                prefix + "Witness", witness, prefix + "Joins", joins, prefix + "Hash", Long.toUnsignedString(hash)));
    }


    static void verify(ServerLevel level, String label, Set<BlockPos> air, Set<BlockPos> shell) {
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
