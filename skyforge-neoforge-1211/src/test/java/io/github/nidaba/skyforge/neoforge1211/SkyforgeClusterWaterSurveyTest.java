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
    void forecastPreservesTheDryCollarNativeDepthAndShell() {
        assertTrue(SkyforgeClusterWaterForecast.projectedBed(100, 92, 8, 12, 60) >= 100);
        assertEquals(92, SkyforgeClusterWaterForecast.projectedBed(100, 92, 8, 28, 60));
        assertEquals(97, SkyforgeClusterWaterForecast.projectedBed(100, 92, 3, 28, 60));
        assertEquals(99, SkyforgeClusterWaterForecast.projectedBed(100, 92, 8, 28, 94));
        assertEquals(100, SkyforgeClusterWaterForecast.projectedBed(100, 92, 0, 28, 60));
    }

    @Test
    void detachedSheetsRequireBothBanksAndRejectGapsAndObstructionsInEitherOrder() {
        var survey = new SkyforgeClusterWaterSurvey();
        for (int x = -2; x <= 1; x++) for (int z = 4; z <= 6; z++) {
            boolean bed = z == 5 && (x == -1 || x == 0);
            survey.add(x, z, bed ? 7 : 12, bed ? 3 : 0, null);
        }
        for (String fault : new String[]{"none", "floor", "bank", "occupied"}) {
            var terrain = new SkyforgeClusterWaterSurvey.Terrain() {
                public boolean barrier(int x, int y, int z) {
                    if (fault.equals("floor") && x == -1 && z == 5 && y == 6) return false;
                    if (fault.equals("bank") && x == 1 && z == 5 && y == 9) return false;
                    return y <= survey.top(x, z);
                }

                public boolean empty(int x, int y, int z) {
                    return !(fault.equals("occupied") && x == 0 && z == 5 && y == 8);
                }
            };
            var expected = survey.landscape(10, terrain, true);
            assertEquals(fault.equals("none") ? 2 : 0, expected.columns().size());
            for (int first : new int[]{-1, 0}) {
                var plan = new SkyforgeClusterWaterPlan(10);
                plan.capture(new ChunkPos(first, 0), 0, survey, terrain);
                assertTrue(plan.select().columns().isEmpty());
                plan.capture(new ChunkPos(-1 - first, 0), 0, survey, terrain);
                assertEquals(expected, plan.select());
                var prepared = plan.prepare().join();
                assertEquals(expected, prepared.choice());
                var mask = new java.util.HashSet<Long>();
                for (var column : expected.columns())
                    for (int y = column.floor() + 1; y <= expected.y(); y++)
                        mask.add(new BlockPos(column.x(), y, column.z()).asLong());
                assertEquals(mask, prepared.mask());
                assertEquals(SkyforgeClusterLakeBed.faces(mask), prepared.faces());
                org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, plan::prepare);
                org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                        () -> plan.capture(new ChunkPos(2, 0), 0, survey, terrain));
            }
        }
    }

    @Test
    void riverHabitatRequiresBothWaterAndProviderRiverIdentity() {
        var survey = new SkyforgeClusterWaterSurvey();
        survey.add(-1, 16, 230, 6, null, 56, true);
        survey.add(0, 16, 236, 0, null, 62, true);
        survey.add(-1, 15, 230, 6, null, 56, false);
        assertTrue(survey.river(-1, 16));
        assertFalse(survey.river(0, 16));
        assertFalse(survey.river(-1, 15));
        assertFalse(survey.river(0, 15));
    }

    @Test
    void reliefCannotMoveTheBlendedWaterline() {
        for (int edge = 1; edge <= 32; edge++) {
            for (int source = 160; source < 470; source++) {
                int top = SkyforgeClusterLandscape.surface(174, source, 192, edge, 150, 480);
                int scaled = SkyforgeClusterLandscape.scaleSurface(174, top, 192, edge, 150, 43);
                assertEquals(Math.max(0, 192 - top), Math.max(0, 192 - scaled));
                if (top <= 200 || edge == 1) assertEquals(top, scaled);
            }
        }
    }

    @Test
    void reliefPreservesWaterAndShoreAndMaintainsUplandOrdering() {
        for (int budget : new int[]{26, 36, 43, 58, 61}) {
            for (int h = -64; h <= 8; h++) assertEquals(h, SkyforgeClusterLandscape.scaleRelief(h, budget));
            int last = 8;
            for (int h = 9; h < 640; h++) {
                int next = SkyforgeClusterLandscape.scaleRelief(h, budget);
                assertTrue(next >= last && next <= last + 1 && next <= budget);
                last = next;
            }
            assertTrue(SkyforgeClusterLandscape.scaleRelief(240, budget)
                    > SkyforgeClusterLandscape.scaleRelief(190, budget));
        }
        assertEquals(61, SkyforgeClusterLandscape.reliefBudget("sf-imp-1526-massif-anchor", 96, 72));
        assertEquals(31, SkyforgeClusterLandscape.reliefBudget("sf-imp-1526-massif-anchor", 48, 72));
        assertEquals(31, SkyforgeClusterLandscape.reliefBudget("sf-imp-1526-massif-anchor", 96, 36));
    }

    @Test
    void translatedShoreCannotDemandMoreThanTheNativeDepth() {
        assertEquals(192, SkyforgeClusterLandscape.retainShore(190, 192, 0, 300));
        assertEquals(190, SkyforgeClusterLandscape.retainShore(184, 192, 2, 300));
        assertEquals(193, SkyforgeClusterLandscape.retainShore(193, 192, 2, 300));
    }

    @Test
    void transferKeepsDisconnectedNativePoolsWithoutFloodingDryDivider() {
        var survey = new SkyforgeClusterWaterSurvey();
        for (int x = -3; x <= 3; x++) for (int z = -2; z <= 2; z++) {
            boolean wet = Math.abs(x) == 1 && Math.abs(z) < 2;
            survey.add(x, z, wet ? 189 : 193, wet ? 3 : 0, null);
        }
        var terrain = new SkyforgeClusterWaterSurvey.Terrain() {
            public boolean barrier(int x, int y, int z) { return y <= survey.top(x, z); }
            public boolean empty(int x, int y, int z) { return y > survey.top(x, z); }
        };
        assertEquals(3, survey.landscape(192, terrain).columns().size());
        var result = survey.landscape(192, terrain, true);
        assertEquals(6, result.columns().size());
        assertTrue(result.columns().stream().allMatch(c -> Math.abs(c.x()) == 1));
    }

    @Test
    void transferKeepsBedAndBanksTogetherAndClosesBeforeTheRim() {
        for (int h = 179; h < 237; h++) {
            assertEquals(h, SkyforgeClusterLandscape.surface(213, h, 192, 28, 130, 270));
        }
        assertEquals(193, SkyforgeClusterLandscape.surface(180, 182, 192, 11, 130, 270));
        assertEquals(180, SkyforgeClusterLandscape.surface(180, 182, 192, 1, 130, 270));
    }

    @Test
    void landscapeRejectsDryIntrusionsUnsurveyedEdgesAndMissingSupport() {
        for (int fault = 0; fault <= 3; fault++) {
            var survey = new SkyforgeClusterWaterSurvey();
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
                if (fault == 1 && x == 2 && z == 0) continue;
                boolean bank = Math.abs(x) == 2 || Math.abs(z) == 2;
                survey.add(x, z, bank ? 193 : 189, bank || (fault == 2 && x == 0) ? 0 : 3, null);
            }
            boolean intact = fault != 3;
            var terrain = new SkyforgeClusterWaterSurvey.Terrain() {
                public boolean barrier(int x, int y, int z) { return intact && y <= survey.top(x, z); }
                public boolean empty(int x, int y, int z) { return y > survey.top(x, z); }
            };
            assertEquals(fault == 0 ? 9 : 0, survey.landscape(192, terrain).columns().size());
        }
    }

    @Test
    void nativeSheetTracksBedStepsAndStopsAtDryOrDisconnectedWater() {
        var survey = new SkyforgeClusterWaterSurvey();
        for (int x = 1150; x <= 1170; x++) {
            for (int z = -12; z <= 65; z++) {
                int depth = x == 1154 ? 0 : x == 1155 ? 2 : 4;
                survey.add(x, z, 188 + Math.floorDiv(57 - z, 4), depth, null,
                        (x >= 1165 ? 65 : 63) - depth);
            }
        }
        var river = new SkyforgeSpineRiver(survey, new SkyforgeClusterWaterSurvey.Terrain() {
            public boolean barrier(int x, int y, int z) { return y <= survey.top(x, z); }
            public boolean empty(int x, int y, int z) { return y > survey.top(x, z); }
        });
        assertTrue(river.plan());
        assertEquals(0, river.channelDepth(1153, 20));
        assertEquals(0, river.channelDepth(1154, 20));
        assertEquals(2, river.channelDepth(1155, 20));
        assertEquals(4, river.channelDepth(1164, 20));
        assertEquals(0, river.channelDepth(1165, 20));
    }

    @Test
    void spineRequiresIntactGroundAndBuildsAConnectedApproachOnAGradedBed() {
        var survey = new SkyforgeClusterWaterSurvey();
        for (int x = 1150; x <= 1170; x++) {
            for (int z = -12; z <= 65; z++) {
                survey.add(x, z, 188 + Math.floorDiv(57 - z, 4), 3, null, 60);
            }
        }
        var terrain = new SkyforgeClusterWaterSurvey.Terrain() {
            boolean intact = true;
            public boolean barrier(int x, int y, int z) { return intact && y <= survey.top(x, z); }
            public boolean empty(int x, int y, int z) { return y > survey.top(x, z); }
        };
        var river = new SkyforgeSpineRiver(survey, terrain);
        assertTrue(river.plan());
        assertTrue(river.length() >= 50);
        assertTrue(river.area() >= 16);
        assertTrue(river.poolCells().size() > river.area());
        terrain.intact = false;
        assertFalse(new SkyforgeSpineRiver(survey, terrain).plan());
    }

    @org.junit.jupiter.api.Test
    void savedFeederUsesMemberAdmissionAndLocalWaterLevel() {
        var stream = new SkyforgeClusterStream();
        var p = new net.minecraft.core.BlockPos(844, 219, -43);
        long[] cells = {p.asLong()};
        stream.load(cells, 217, p::equals);
        assertEquals(true, stream.has(p));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> stream.load(cells, 217, q -> false));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> stream.load(cells, 220, p::equals));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> stream.load(new long[]{p.asLong(), p.asLong()}, 217, p::equals));
    }

    @Test
    void earlyFormationNeedsBothBanksAndWaterAndPreservesCapRimAndLake() {
        int[] tile = new int[225];
        java.util.Arrays.fill(tile, 62 << 8);
        assertEquals(0, SkyforgeClusterFormation.cut(tile, 112, 15, 280, 230, 1));
        java.util.Arrays.fill(tile, (60 << 8) | 3);
        assertEquals(0, SkyforgeClusterFormation.cut(tile, 112, 15, 280, 230, 1));
        for (int i = 0; i < tile.length; i++) if (i % 15 >= 7) tile[i] = 63 << 8;
        assertEquals(5, SkyforgeClusterFormation.cut(tile, 112, 15, 280, 230, 1));
        assertEquals(0, SkyforgeClusterFormation.cut(tile, 112, 15, 280, 230, 0));
        assertEquals(0, SkyforgeClusterFormation.cut(tile, 112, 15, 264, 230, 1));
        assertEquals(1, SkyforgeClusterFormation.cut(tile, 112, 15, 280, 274, 1));
        tile[112] = 74 << 8;
        assertEquals(0, SkyforgeClusterFormation.cut(tile, 112, 15, 280, 230, 1));
    }
    @Test
    void valleyFollowsLocalDatumPreservesNativeCliffsAndFadesOut() {
        for (int y : new int[]{-8, 260, 370}) {
            assertEquals(y + 1, SkyforgeClusterValley.target(y + 4, y, -3, 1));
            assertEquals(y + 4, SkyforgeClusterValley.target(y + 4, y, 5, 1));
            assertEquals(y + 4, SkyforgeClusterValley.target(y + 4, y, 0, 9));
            assertEquals(y + 6, SkyforgeClusterValley.target(y + 10, y, 1, 1));
            var p = new BlockPos(15, y + 4, 0);
            assertTrue(SkyforgeClusterValley.safe(new Fixture(null, null), p, y + 1));
            assertFalse(SkyforgeClusterValley.safe(new Fixture(new BlockPos(16, y - 1, 0), null), p, y + 1));
        }
    }

    @Test
    void nativePoolDepthRespectsNarrowBanksAndTheLakeDatum() {
        assertEquals(0, SkyforgeClusterStream.extraDepth(0, 4, 10));
        assertEquals(0, SkyforgeClusterStream.extraDepth(5, 1, 10));
        assertEquals(0, SkyforgeClusterStream.extraDepth(5, 4, 0));
        assertEquals(1, SkyforgeClusterStream.extraDepth(5, 4, 1));
        assertEquals(1, SkyforgeClusterStream.extraDepth(3, 3, 8));
        assertEquals(2, SkyforgeClusterStream.extraDepth(6, 4, 8));
    }
    @Test
    void sedimentOnlyFollowsWetProviderColumnsAndRequiresStableSupport() {
        var survey = new SkyforgeClusterWaterSurvey();
        var key = net.minecraft.resources.ResourceLocation.parse("minecraft:gravel");
        survey.add(-1, 16, 301, true, key);
        survey.add(0, 16, 302, false, key);
        assertEquals(Blocks.GRAVEL, SkyforgeClusterLakeBed.sediment(survey.sediment(-1, 16), Blocks.CLAY, true));
        assertEquals(Blocks.CLAY, SkyforgeClusterLakeBed.sediment(survey.sediment(0, 16), Blocks.CLAY, true));
        assertEquals(Blocks.CLAY, SkyforgeClusterLakeBed.sediment(key, Blocks.CLAY, false));
        assertEquals(Blocks.CLAY, SkyforgeClusterLakeBed.sediment(
                net.minecraft.resources.ResourceLocation.parse("example:gravel"), Blocks.CLAY, true));
    }

    @Test
    void streamNeedsTwoSolidLayersAndCannotFollowTheSurveyEdge() {
        var survey = new SkyforgeClusterWaterSurvey();
        for (int x = 0; x <= 6; x++) {
            for (int z = -1; z <= 1; z++) {
                survey.add(x, z, z == 0 ? 9 + x : 17, x == 0);
            }
        }
        var lake = new SkyforgeClusterWaterSurvey.Choice(10,
                java.util.List.of(new SkyforgeClusterWaterSurvey.Fill(0, 0, 9)));
        var channel = survey.channel(lake, new Fixture(null, null));
        assertEquals(5, channel.size());
        assertEquals(13, channel.getFirst().surface());
        assertTrue(survey.channel(lake, new Fixture(new BlockPos(2, 8, 0), null)).isEmpty());
    }

    @Test
    void feederCrossesFlatsWithoutCyclesAndStopsAtCliffsAndGaps() {
        var survey = new SkyforgeClusterWaterSurvey();
        int[] heights = {8, 10, 10, 12, 15};
        for (int i = 0; i < heights.length; i++) survey.add(i, 0, heights[i], i == 0);
        survey.add(3, 2, 13, false);
        survey.add(3, -1, 11, false);
        var lake = new SkyforgeClusterWaterSurvey.Choice(10,
                java.util.List.of(new SkyforgeClusterWaterSurvey.Fill(0, 0, 8)));
        var route = survey.feeder(lake);
        assertEquals(3, route.size());
        assertEquals(3, route.getFirst().x());
        assertEquals(1, route.getLast().x());
    }

    @Test
    void sedimentRequiresSubmergedSoilAndPreservesOtherRock() {
        assertEquals(Blocks.CLAY, SkyforgeClusterLakeBed.material(Blocks.DIRT.defaultBlockState(), true, 2));
        assertEquals(Blocks.DIRT, SkyforgeClusterLakeBed.material(Blocks.GRASS_BLOCK.defaultBlockState(), true, 3));
        assertEquals(Blocks.GRASS_BLOCK, SkyforgeClusterLakeBed.material(Blocks.GRASS_BLOCK.defaultBlockState(), false, 0));
        assertEquals(Blocks.STONE, SkyforgeClusterLakeBed.material(Blocks.DEEPSLATE.defaultBlockState(), false, 1));
        assertEquals(Blocks.TUFF, SkyforgeClusterLakeBed.material(Blocks.TUFF.defaultBlockState(), true, 1));
    }

    @Test
    void discoversProviderBackedWaterAtLocalElevationAndRejectsAnOpenRim() {
        for (int y : new int[]{-10, 259, 320}) {
            var survey = new SkyforgeClusterWaterSurvey();
            for (int x = -4; x <= 1; x++) {
                for (int z = 12; z <= 17; z++) {
                    if (x == 1 && z == 14) continue;
                    boolean bed = x > -4 && x < 1 && z > 12 && z < 17;
                    survey.add(x, z, bed ? y - 2 : y, bed);
                }
            }
            var terrain = new Fixture(null, null);
            assertEquals(null, survey.choose(terrain));
            survey.add(1, 14, y, false);
            var choice = survey.choose(terrain);
            assertEquals(16, choice.columns().size());
            assertTrue(survey.stillValid(choice, terrain));
            assertFalse(survey.stillValid(choice, new Fixture(null, new BlockPos(0, y - 1, 14))));
            assertEquals(y - 1, choice.y());
            assertEquals(null, survey.choose(new Fixture(null, new BlockPos(0, y - 1, 14))));
        }
    }

    @Test
    void fillRejectsIncompleteBanksObstructionsAndThinFloorsBeforeAnyWrite() {
        var survey = new SkyforgeClusterWaterSurvey();
        var clear = new Fixture(null, null);
        for (int x = 14; x <= 18; x++) {
            for (int z = -1; z <= 1; z++) {
                if (x == 18 && z == 0) continue;
                boolean bed = x > 14 && x < 18 && z == 0;
                survey.add(x, z, bed ? 8 : 10, bed && x != 17);
            }
        }
        assertTrue(survey.connectedFill(15, 10, 0, clear).isEmpty());
        survey.add(18, 0, 10, false);
        assertEquals(3, survey.connectedFill(15, 10, 0, clear).size());
        assertTrue(survey.connectedFill(15, 10, 0, new Fixture(null, new BlockPos(17, 9, 0))).isEmpty());
        assertTrue(survey.connectedFill(15, 10, 0, new Fixture(new BlockPos(16, 7, 0), null)).isEmpty());
        assertTrue(survey.connectedFill(15, 10, 0, new Fixture(new BlockPos(18, 9, 0), null)).isEmpty());
        assertTrue(survey.connectedFill(15, 11, 0, clear).isEmpty());
    }

    private record Fixture(BlockPos hole, BlockPos obstruction) implements SkyforgeClusterWaterSurvey.Terrain {
        public boolean barrier(int x, int y, int z) {
            return !new BlockPos(x, y, z).equals(hole);
        }

        public boolean empty(int x, int y, int z) {
            return !new BlockPos(x, y, z).equals(obstruction);
        }
    }

    @Test
    void requiresWholeConnectedPoolAcrossChunkEdgeAndRejectsHiddenLeaks() {
        var survey = new SkyforgeClusterWaterSurvey();
        for (int x = 14; x <= 17; x++) {
            for (int z = -1; z <= 1; z++) {
                boolean interior = z == 0 && (x == 15 || x == 16);
                survey.add(x, z, interior ? 8 : 10, x == 15 && z == 0);
            }
        }
        var clear = survey.evidence("test", new Fixture(null, null));
        assertEquals(2, clear.get("testClearPoolArea"));
        assertEquals(1, clear.get("testClearPoolWet"));
        assertEquals(9, clear.get("testClearPoolY"));
        assertEquals(2, clear.get("testClearPoolVolume"));
        for (var gap : new BlockPos[] {new BlockPos(16, 7, 0), new BlockPos(15, 8, 0),
                new BlockPos(17, 9, 0), new BlockPos(15, 9, -1)}) {
            var leaking = survey.evidence("test", new Fixture(gap, null));
            assertEquals(0, leaking.get("testBoundedPoolArea"));
        }
        var blocked = survey.evidence("test", new Fixture(null, new BlockPos(16, 9, 0)));
        assertEquals(2, blocked.get("testBoundedPoolArea"));
        assertEquals(1, blocked.get("testBoundedPoolOccupied"));
        assertEquals(0, blocked.get("testClearPoolArea"));
        assertFalse(blocked.containsKey("testShallowPoolArea"));
    }

    @Test
    void comparesLowerProviderBackedLevelWithoutIgnoringExistingPlants() {
        var survey = new SkyforgeClusterWaterSurvey();
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                int radius = Math.max(Math.abs(x), Math.abs(z));
                survey.add(x, z, radius * 8, radius == 0 || x == 1);
            }
        }
        var result = survey.evidence("test", new SkyforgeClusterWaterSurvey.Terrain() {
            public boolean barrier(int x, int y, int z) { return true; }
            public boolean empty(int x, int y, int z) { return y != 1; }
            public boolean vegetation(int x, int y, int z) { return y == 1; }
        });
        assertEquals(9, result.get("testBoundedPoolArea"));
        assertEquals(1, result.get("testShallowPoolArea"));
        assertEquals(1, result.get("testMajorityPoolArea"));
        assertEquals(1, result.get("testMajorityPoolVegetation"));
        assertEquals(0, result.get("testClearPoolArea"));
    }

    @Test
    void countsOnlyWaterDirectlyOnTheProviderBed() {
        var chunk = MinecraftTestChunkFactory.protoChunk(new ChunkPos(0, 0));
        for (int x = 0; x < 3; x++) {
            chunk.setBlockState(new BlockPos(x, 64, 0), Blocks.STONE.defaultBlockState(), false);
        }
        chunk.setBlockState(new BlockPos(0, 65, 0), Blocks.WATER.defaultBlockState(), false);
        chunk.setBlockState(new BlockPos(0, 66, 0), Blocks.WATER.defaultBlockState(), false);
        chunk.setBlockState(new BlockPos(0, 68, 0), Blocks.WATER.defaultBlockState(), false);
        chunk.setBlockState(new BlockPos(1, 65, 0), Blocks.LAVA.defaultBlockState(), false);
        chunk.setBlockState(new BlockPos(2, 66, 0), Blocks.WATER.defaultBlockState(), false);
        var snapshot = MinecraftNativeSurfaceSnapshot.capture(chunk);
        assertTrue(snapshot.waterAboveBed(0, 0));
        assertEquals(2, snapshot.waterDepth(0, 0));
        assertEquals(0, snapshot.waterDepth(2, 0));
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
