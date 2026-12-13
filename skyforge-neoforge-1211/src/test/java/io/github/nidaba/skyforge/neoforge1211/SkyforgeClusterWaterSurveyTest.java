package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.Test;

final class SkyforgeClusterWaterSurveyTest {
    @Test
    void countsOnlyWaterDirectlyOnTheProviderBed() {
        var chunk = MinecraftTestChunkFactory.protoChunk(new ChunkPos(0, 0));
        for (int x = 0; x < 3; x++) {
            chunk.setBlockState(new BlockPos(x, 64, 0), Blocks.STONE.defaultBlockState(), false);
        }
        chunk.setBlockState(new BlockPos(0, 65, 0), Blocks.WATER.defaultBlockState(), false);
        chunk.setBlockState(new BlockPos(1, 65, 0), Blocks.LAVA.defaultBlockState(), false);
        chunk.setBlockState(new BlockPos(2, 66, 0), Blocks.WATER.defaultBlockState(), false);
        var snapshot = MinecraftNativeSurfaceSnapshot.capture(chunk);
        assertTrue(snapshot.waterAboveBed(0, 0));
        assertFalse(snapshot.waterAboveBed(1, 0));
        assertFalse(snapshot.waterAboveBed(2, 0));
        assertEquals(64, snapshot.surface(0, 0).orElseThrow().worldY());
    }

    @Test
    void lowestSaddleControlsDepthAcrossChunksAndMissingGroundDrains() {
        for (boolean gap : new boolean[] {false, true}) {
            var survey = new SkyforgeClusterWaterSurvey();
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    if (gap && x == 1 && z == 0) continue;
                    int y = Math.max(Math.abs(x), Math.abs(z)) == 2 ? 14 : 8;
                    if (x == -2 && z == 0) y = 10;
                    survey.add(x, z, y, x == 0);
                }
            }
            var result = survey.evidence("test");
            assertEquals(5, result.get("testProviderWaterBeds"));
            assertEquals(gap ? 0 : 9, result.get("testDepressionColumns"));
            assertEquals(gap ? 0 : 3, result.get("testWetDepressionColumns"));
            assertEquals(gap ? 0 : 2, result.get("testMaxSpillDepth"));
        }
    }
}
