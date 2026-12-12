package io.github.nidaba.skyforge.neoforge1211;

import io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId;
import java.util.BitSet;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

/** Confirmed writes before decoration of a single-owner alpha review chunk. */
final class SkyforgeClusterGround {
    private final SkyIslandWorldVolumeId owner;
    private final ChunkPos chunk;
    private final int minimumY;
    private final BitSet solids;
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
        if (terrain.candidateVolumeReferences() != 1 || result.candidateVolumeReferences() != 1) {
            throw new IllegalArgumentException("cluster ground requires a single terrain owner");
        }
        this.owner = owner;
        chunk = terrain.chunkPos();
        minimumY = terrain.minimumY();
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
            support[localX / 4 + 4 * (localZ / 4)].include(minimumY + (i >> 8));
        }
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
