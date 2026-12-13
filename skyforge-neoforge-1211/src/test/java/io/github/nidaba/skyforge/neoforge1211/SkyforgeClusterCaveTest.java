package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

final class SkyforgeClusterCaveTest {
    @Test
    void alternateSurveyExcludesSameHillsideRegardlessOfElevation() {
        var origin = new BlockPos(-12, 100, 10);
        assertTrue(SkyforgeClusterSlopeSearch.nearby(origin, origin.offset(-15, 40, 15)));
        assertFalse(SkyforgeClusterSlopeSearch.nearby(origin, origin.offset(0, 0, -16)));
    }

    @Test
    void generatedSlopeRequiresReliefAndWorksAcrossMirroredChunks() {
        for (int sign : new int[]{-1, 1}) {
            var mouth = new BlockPos(0, 100, 0);
            var landing = new BlockPos(sign * 25, 70, 20);
            var end = landing.south();
            assertEquals(null, SkyforgeClusterSlopeSearch.candidate((x,z) -> 100, mouth, landing, end));
            var option = SkyforgeClusterSlopeSearch.candidate((x,z) -> 100 + sign * x, mouth, landing, end);
            var air = new java.util.HashSet<>(SkyforgeClusterSlopeSearch.shape(option));
            air.add(landing);
            air.add(landing.above());
            assertTrue(SkyforgeClusterCaveRoute.distance(air, mouth, landing) >= 45);
            assertTrue(SkyforgeClusterCaveRoute.distance(air, landing, mouth) >= 45);
            var narrow = new java.util.HashSet<>(SkyforgeClusterSlopeSearch.shape(option, true));
            assertTrue(narrow.size() < air.size());
            narrow.add(landing);
            narrow.add(landing.above());
            assertTrue(SkyforgeClusterCaveRoute.distance(narrow, mouth, landing) >= 45);
        }
    }

    @Test
    void westEntranceReachesNativeLandingWithReversibleClearance() {
        var air = new java.util.HashSet<>(SkyforgeClusterEntrance.shape());
        var join = SkyforgeClusterEntrance.JOIN;
        air.add(join);
        air.add(join.above());
        var mouth = SkyforgeClusterEntrance.MOUTH;
        assertTrue(SkyforgeClusterCaveRoute.distance(air, mouth, join) >= 50);
        assertTrue(SkyforgeClusterCaveRoute.distance(air, join, mouth) >= 50);
        assertFalse(air.contains(mouth.below()));
        assertFalse(air.contains(join.below()));
    }

    @Test
    void requiresJumpClearanceAndNeverCountsAConnectedAirShaftAsAWalk() {
        var p = new BlockPos(15, 220, -1);
        var high = p.east().above();
        var cells = new java.util.HashSet<>(Set.of(p, p.above(), high, high.above()));
        assertEquals(0, SkyforgeClusterCaveRoute.best(cells).span());
        assertEquals(-1, SkyforgeClusterCaveRoute.distance(cells, p, high));
        cells.add(p.above(2));
        assertEquals(1, SkyforgeClusterCaveRoute.distance(cells, p, high));
        assertEquals(1, SkyforgeClusterCaveRoute.distance(cells, high, p));
        assertEquals(1, SkyforgeClusterCaveRoute.best(cells).span());
        cells.add(high.east().above(2));
        cells.add(high.east().above(3));
        assertEquals(2, SkyforgeClusterCaveRoute.best(cells).floorCells());
    }

    @Test
    void countsOnlyReachableFloorAndChoosesStableEndpoints() {
        var air = new java.util.LinkedHashSet<BlockPos>();
        for (int x = -3; x <= 3; x++) {
            var p = new BlockPos(x, 210, 0);
            air.add(p);
            air.add(p.above());
        }
        var route = SkyforgeClusterCaveRoute.best(air);
        assertEquals(6, route.span());
        assertEquals(6, SkyforgeClusterCaveRoute.distance(air, route.start(), route.end()));
        assertEquals(7, route.floorCells());
        assertEquals(route, SkyforgeClusterCaveRoute.best(air.reversed()));
        air.remove(new BlockPos(0, 211, 0));
        assertEquals(-1, SkyforgeClusterCaveRoute.distance(air, route.start(), route.end()));
        assertEquals(2, SkyforgeClusterCaveRoute.best(air).span());
    }

    @Test
    void prefersSubstantialNativeOverlapWithoutJoiningSeparateComponents() {
        var candidates = new java.util.LinkedHashSet<BlockPos>();
        for (int x = 0; x < 90; x++) candidates.add(new BlockPos(x, 215, 0));
        for (int x = 0; x < 64; x++) candidates.add(new BlockPos(x, 224, 0));
        for (int x = 0; x < 20; x++) candidates.add(new BlockPos(x, 200, 0));
        var selected = SkyforgeClusterCave.select(candidates, p -> p.getY() == 200
                || (p.getY() == 224 && p.getX() < 5));
        assertEquals(64, selected.size());
        assertTrue(selected.stream().allMatch(p -> p.getY() == 224));
    }

    @Test
    void protectsRoofFloorAndOffsetLeaksIncludingAcrossChunkBoundaries() {
        var p = new BlockPos(15, 220, -1);
        for (var hole : Set.of(p, p.above(3), p.below(2), p.offset(1, 1, 1), p.east(3))) {
            assertFalse(SkyforgeClusterCave.buffered(p, q -> !hole.equals(q)));
        }
        assertTrue(SkyforgeClusterCave.buffered(p, q -> !q.equals(p.above(4))));
    }

    @Test
    void separatesCornerContactsButJoinsAcrossChunks() {
        var p = new BlockPos(15, 220, -1);
        var diagonal = p.offset(2, 1, 0);
        var candidates = Set.of(p, p.east(), p.below(), diagonal, diagonal.above());
        assertEquals(Set.of(p, p.east(), p.below()), SkyforgeClusterCave.largest(candidates));
        assertTrue(SkyforgeClusterCave.largest(Set.of()).isEmpty());
    }
}
