package io.github.nidaba.skyforge.neoforge1211;

import io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId;
import java.util.BitSet;
import java.util.Optional;
import java.util.OptionalInt;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

/** Confirmed writes before decoration of a single-owner alpha review chunk. */
final class SkyforgeClusterGround {
    final java.util.Set<Long> grassWrites = new java.util.HashSet<>();
    final SkyforgeClusterBiomeField field = new SkyforgeClusterBiomeField();
    boolean belongsTo(SkyIslandWorldVolumeId expected) { return owner.equals(expected); }

    boolean covered(BlockPos p, int depth) {
        return owns(owner, p.above(depth));
    }

    boolean buried(BlockPos base) {
        for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) {
            var p = base.offset(x, 0, z);
            if (!owns(owner, p) || !owns(owner, p.above(11))) return false;
        }
        return true;
    }
    SkyforgeSurfaceComparison comparison;
    SkyforgeClusterGeology.Hosts geology;
    boolean oresFinished;
    int rockUpdates, oreUpdates;

    boolean oreHost(SkyIslandWorldVolumeId expected, BlockPos p) {
        if (geology == null || !owns(expected, p)) return false;
        int i = (p.getY() - minimumY) * 256 + (p.getZ() & 15) * 16 + (p.getX() & 15);
        return geology.oreHosts().get(i);
    }

    boolean wasStone(BlockPos p, net.minecraft.world.level.block.state.BlockState state) {
        if (geology == null || p.getY() < minimumY) return state.is(net.minecraft.world.level.block.Blocks.STONE);
        int i = (p.getY() - minimumY) * 256 + (p.getZ() & 15) * 16 + (p.getX() & 15);
        return geology.wasStone(i, state);
    }
    final SkyforgeClusterProviderCaveSurvey.Sample caveSample;
    volatile java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> earlyAir = java.util.Map.of();
    int earlyCarvers;
    volatile long earlyNanos;
    private BitSet buriedRock;

    void captureBuriedRock(net.minecraft.world.level.chunk.ChunkAccess terrain) {
        var mask = new BitSet();
        for (int i = solids.nextSetBit(0); i >= 0; i = solids.nextSetBit(i + 1)) {
            int y = minimumY + (i >> 8);
            if (tops[i & 255] - y < 8) continue;
            var section = terrain.getSection(terrain.getSectionIndex(y));
            if (SkyforgeClusterGeology.host(section.getBlockState(i & 15, y & 15, (i >> 4) & 15))) mask.set(i);
        }
        buriedRock = mask;
    }

    boolean buriedRock(BlockPos p) {
        return buriedRock != null && p.getY() >= minimumY
                && buriedRock.get((p.getY() - minimumY) * 256 + (p.getZ() & 15) * 16 + (p.getX() & 15));
    }
    final int sourceWater;
    private final SkyIslandWorldVolumeId owner;
    private final ChunkPos chunk;
    private final int minimumY;
    private final BitSet solids;
    private final int[] depths = new int[256];
    private final BitSet river = new BitSet(256);
    private final int[] nativeTops = new int[256];
    private final net.minecraft.resources.ResourceLocation[] sediments = new net.minecraft.resources.ResourceLocation[256];
    private final int[] tops = new int[256];
    private final int[] referenceTops;
    private final QuartSupport[] support = new QuartSupport[16];

    static final class QuartSupport {
        private int bottom = Integer.MAX_VALUE;
        private int top = Integer.MIN_VALUE;

        void include(int y) {
            bottom = Math.min(bottom, y);
            top = Math.max(top, y);
        }

        boolean mayIntersect(int quartY) {
            long first = (long) quartY * 4;
            return bottom <= top && first + 3 >= bottom && first <= (long) top + 1;
        }
    }

    SkyforgeClusterGround(SkyIslandWorldVolumeId owner, MinecraftChunkMaterialization terrain,
            MinecraftChunkWriteResult result, BitSet written) {
        this(owner, terrain, result, written, Optional.empty());
    }

    SkyforgeClusterGround(SkyIslandWorldVolumeId owner, MinecraftChunkMaterialization terrain,
            MinecraftChunkWriteResult result, BitSet written, Optional<MinecraftNativeSurfaceSnapshot> provider) {
        this(owner, terrain, result, written, provider, null);
    }

    SkyforgeClusterGround(SkyIslandWorldVolumeId owner, MinecraftChunkMaterialization terrain,
            MinecraftChunkWriteResult result, BitSet written, Optional<MinecraftNativeSurfaceSnapshot> provider,
            int[] referenceTops) {
        this.referenceTops = referenceTops;
        if (terrain.candidateVolumeReferences() != 1 || result.candidateVolumeReferences() != 1) {
            throw new IllegalArgumentException("cluster ground requires a single terrain owner");
        }
        this.owner = owner;
        caveSample = provider.map(snapshot -> snapshot.caveSample).orElse(null);
        sourceWater = provider.map(snapshot -> snapshot.seaLevel() - 1).orElse(0);
        chunk = terrain.chunkPos();
        java.util.Arrays.fill(nativeTops, Integer.MIN_VALUE);
        provider.ifPresent(snapshot -> {
            for (int i = 0; i < 256; i++) {
                var surface = snapshot.surface(i & 15, i >> 4);
                if (surface.isPresent()) nativeTops[i] = surface.get().worldY();
                if (snapshot.waterAboveBed(i & 15, i >> 4)) {
                    depths[i] = snapshot.waterDepth(i & 15, i >> 4);
                    if (snapshot.waterBiome(i) == 1) river.set(i);
                    sediments[i] = surface.map(MinecraftNativeSurfaceSnapshot.NativeSurface::blockKey).orElse(null);
                }
            }
        });
        minimumY = terrain.minimumY();
        java.util.Arrays.fill(tops, Integer.MIN_VALUE);
        java.util.Arrays.setAll(support, ignored -> new QuartSupport());
        solids = (BitSet) written.clone();
        if (solids.cardinality() != result.solidBlockCount()) {
            throw new IllegalStateException("cluster ground write accounting mismatch at " + chunk);
        }
        for (int i = solids.nextSetBit(0); i >= 0; i = solids.nextSetBit(i + 1)) {
            if (SkyforgeMinecraftBlockPalette.AIR.equals(terrain.blockKeyAtLinearIndex(i))) {
                throw new IllegalStateException("unexpected cluster ground write at " + chunk);
            }
            int localX = i & 15;
            int localZ = (i >> 4) & 15;
            tops[i & 255] = minimumY + (i >> 8);
            support[localX / 4 + 4 * (localZ / 4)].include(minimumY + (i >> 8));
        }
    }

    void survey(SkyIslandWorldVolumeId expected, SkyforgeClusterWaterSurvey survey) {
        if (!owner.equals(expected)) throw new IllegalArgumentException("wrong island for water survey");
        for (int i = 0; i < tops.length; i++) {
            if (tops[i] == Integer.MIN_VALUE) continue;
            survey.add(chunk.getMinBlockX() + (i & 15), chunk.getMinBlockZ() + (i >> 4),
                    tops[i], depths[i], sediments[i], nativeTops[i], river.get(i));
        }
    }

    // Opaque identity changes on replacement or any edit to the ownership ceiling.
    private Object ownershipStamp = new Object();
    Object ownershipStamp() { return ownershipStamp; }

    // The biome support mask represents the original authored volume. Physical
    // attachment and terrain queries use the newly exposed top after a bank cut.
    void lowerBank(BlockPos p) {
        int column = (p.getX() & 15) + 16 * (p.getZ() & 15);
        if (!owns(owner, p)) throw new IllegalStateException("Unowned valley floor " + p);
        tops[column] = p.getY();
        ownershipStamp = new Object();
    }

    // The rigid cave translation uses relief before stream erosion. Ownership
    // and shell checks must still consult actual written solids and lowered tops.
    int caveDatum(int column, int actual) {
        return referenceTops == null || referenceTops[column] == Integer.MIN_VALUE
                ? actual : referenceTops[column];
    }

    boolean owns(SkyIslandWorldVolumeId expected, BlockPos pos) {
        if (!contains(expected, pos.getX(), pos.getZ()) || pos.getY() < minimumY) return false;
        int column = (pos.getX() & 15) + 16 * (pos.getZ() & 15);
        return pos.getY() <= tops[column] && solids.get(column + 256 * (pos.getY() - minimumY));
    }

    int quartCenterTop(int index) {
        return tops[2 + 4 * (index & 3) + 16 * (2 + 4 * (index >> 2))];
    }

    // Acceptance only. Preserve the exact written support, including gaps between runs.
    void shellColumns(java.util.Map<Long, SkyforgeClusterShell.Column> columns) {
        int[] low = new int[256];
        java.util.Arrays.fill(low, Integer.MAX_VALUE);
        for (int i = solids.nextSetBit(0); i >= 0; i = solids.nextSetBit(i + 1)) {
            int column = i & 255;
            if (low[column] == Integer.MAX_VALUE) low[column] = minimumY + (i >> 8);
        }
        for (int i = 0; i < 256; i++) {
            if (low[i] == Integer.MAX_VALUE) continue;
            long key = BlockPos.asLong(chunk.getMinBlockX() + (i & 15), 0, chunk.getMinBlockZ() + (i >> 4));
            if (columns.put(key, new SkyforgeClusterShell.Column(low[i], tops[i])) != null)
                throw new IllegalStateException("Duplicate shell column " + BlockPos.of(key));
        }
    }

    boolean contains(SkyIslandWorldVolumeId expected, int x, int z) {
        return owner.equals(expected) && (x >> 4) == chunk.x && (z >> 4) == chunk.z;
    }

    OptionalInt firstFree(SkyIslandWorldVolumeId expected, int x, int z, int minY, int height) {
        if (!contains(expected, x, z)) return OptionalInt.empty();
        int column = (x & 15) + 16 * (z & 15);
        int top = Math.min(tops[column], Math.addExact(minY, height) - 1);
        for (int y = top; y >= Math.max(minimumY, minY); y--) {
            if (solids.get(column + 256 * (y - minimumY))) return OptionalInt.of(y + 1);
        }
        return OptionalInt.empty();
    }

    Optional<BlockPos> sample(SkyIslandWorldVolumeId expected, int quartX, int quartY, int quartZ) {
        if (!owner.equals(expected) || (quartX >> 2) != chunk.x || (quartZ >> 2) != chunk.z) {
            throw new IllegalArgumentException("cluster ground outside its owner or chunk");
        }
        int x = quartX * 4;
        int z = quartZ * 4;
        // The layer just below the quart can support its first air cell. No higher
        // atmosphere belongs to the island. Preserve Y/Z/X and solid-before-support order.
        int start = quartY * 4 - minimumY;
        if (!support[(quartX & 3) + 4 * (quartZ & 3)].mayIntersect(quartY)) return Optional.empty();
        for (int y = start; y < start + 4; y++) {
            for (int dz = 0; dz < 4; dz++) {
                int index = (y << 8) + (((z + dz) & 15) << 4) + (x & 15);
                for (int dx = 0; dx < 4; dx++, index++) {
                    if (index >= 0 && solids.get(index)) {
                        return Optional.of(new BlockPos(x + dx, minimumY + y, z + dz));
                    }
                    if (index >= 256 && solids.get(index - 256)) {
                        return Optional.of(new BlockPos(x + dx, minimumY + y - 1, z + dz));
                    }
                }
            }
        }
        return Optional.empty();
    }
}
