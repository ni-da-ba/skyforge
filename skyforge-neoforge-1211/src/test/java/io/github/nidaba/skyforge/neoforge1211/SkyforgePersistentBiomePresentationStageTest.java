package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

final class SkyforgePersistentBiomePresentationStageTest {
    @Test
    void onlyWrittenGroundAndItsFirstAirCellCanClaimReviewBiomes() {
        var owner = new SkyIslandWorldVolumeId(42L, "test", 0, 0, 17L);
        var keys = new ResourceLocation[32 * 256];
        Arrays.fill(keys, SkyforgeMinecraftBlockPalette.AIR);
        keys[15 + 16 * 8 + 256 * 19] = SkyforgeMinecraftBlockPalette.STONE;
        keys[15 + 16 * 8 + 256 * 3] = SkyforgeMinecraftBlockPalette.STONE;
        var terrain = new MinecraftChunkMaterialization(new ChunkPos(-1, 2), -8, 32, keys, 1);
        var written = new java.util.BitSet();
        written.set(15 + 16 * 8 + 256 * 19);
        written.set(15 + 16 * 8 + 256 * 3);
        var ground = new SkyforgeClusterGround(owner, terrain, new MinecraftChunkWriteResult(2, 2, 1), written);
        assertEquals(12, ground.firstFree(owner, -1, 40, -8, 32).orElseThrow());
        assertEquals(-4, ground.firstFree(owner, -1, 40, -8, 18).orElseThrow());
        assertTrue(ground.firstFree(owner, -1, 40, -4, 10).isEmpty());
        assertTrue(ground.firstFree(owner, -2, 40, -8, 32).isEmpty());
        assertTrue(ground.firstFree(owner, 15, 40, -8, 32).isEmpty());
        assertTrue(ground.owns(owner, new BlockPos(-1, 11, 40)));
        assertFalse(ground.owns(owner, new BlockPos(-1, 0, 40)));
        assertFalse(ground.owns(owner, new BlockPos(15, 11, 40)));
        assertFalse(ground.owns(new SkyIslandWorldVolumeId(42L, "other", 0, 0, 18L), new BlockPos(-1, 11, 40)));
        assertEquals(new BlockPos(-1, 11, 40), ground.sample(owner, -1, 2, 10).orElseThrow());
        assertEquals(new BlockPos(-1, 11, 40), ground.sample(owner, -1, 3, 10).orElseThrow());
        assertEquals(12, SkyforgePersistentBiomePresentationStage.paletteY(
                ground.sample(owner, -1, 3, 10).orElseThrow().getY(), 3));
        assertEquals(11, SkyforgePersistentBiomePresentationStage.paletteY(11, 2));
        assertEquals(-4, SkyforgePersistentBiomePresentationStage.paletteY(-5, -1));
        assertEquals(new BlockPos(-1, -5, 40), ground.sample(owner, -1, -1, 10).orElseThrow());
        assertTrue(ground.sample(owner, -1, 0, 10).isEmpty());
        assertTrue(ground.sample(owner, -1, 4, 10).isEmpty());
        assertTrue(ground.sample(owner, -2, 2, 10).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> ground.sample(owner, 0, 2, 10));
        assertThrows(IllegalArgumentException.class, () -> ground.sample(
                new SkyIslandWorldVolumeId(42L, "other", 0, 0, 18L), -1, 2, 10));
        assertThrows(IllegalStateException.class, () -> new SkyforgeClusterGround(
                owner, terrain, new MinecraftChunkWriteResult(1, 1, 1), written));
        written.clear(15 + 16 * 8 + 256 * 19);
        var partial = new SkyforgeClusterGround(owner, terrain, new MinecraftChunkWriteResult(1, 1, 1), written);
        assertTrue(partial.sample(owner, -1, 2, 10).isEmpty());
        assertEquals(-4, partial.firstFree(owner, -1, 40, -8, 32).orElseThrow());
        assertTrue(ground.sample(owner, -1, 2, 10).isPresent());
    }

    @Test
    void reviewFilterIncludesFirstFreeAirAndNegativeQuartBoundaries() {
        for (int bottom = -12; bottom <= 12; bottom++) {
            for (int top = bottom; top <= 16; top++) {
                var support = new SkyforgeClusterGround.QuartSupport();
                assertFalse(support.mayIntersect(0));
                support.include(bottom);
                support.include(top);
                for (int q = -5; q <= 6; q++) {
                    boolean expected = false;
                    for (int y = bottom; y <= top; y++) {
                        expected |= Math.floorDiv(y, 4) == q || Math.floorDiv(y + 1, 4) == q;
                    }
                    assertEquals(expected, support.mayIntersect(q));
                }
            }
        }
    }

    @Test
    void slopedQuartAdmitsBothExtremesForExactInspection() {
        var support = new SkyforgeClusterGround.QuartSupport();
        support.include(15);
        support.include(-12);
        assertTrue(support.mayIntersect(-3));
        assertTrue(support.mayIntersect(4));
        assertFalse(support.mayIntersect(-4));
        assertFalse(support.mayIntersect(5));
    }
}
