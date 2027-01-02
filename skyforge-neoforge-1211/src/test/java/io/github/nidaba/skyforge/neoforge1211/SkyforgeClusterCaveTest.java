package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

final class SkyforgeClusterCaveTest {
    @Test
    void trialJournalMustMatchSeedFormatAndBothChunkCoordinates() {
        var pos = new net.minecraft.world.level.ChunkPos(-1, 0);
        var chunk = new net.minecraft.nbt.CompoundTag();
        chunk.putInt("xPos", -1);
        chunk.putInt("zPos", 0);
        chunk.put("sections", new net.minecraft.nbt.ListTag());
        assertFalse(SkyforgeClusterWaterCheckpoint.matches(chunk, pos, 0));
        var journal = new net.minecraft.nbt.CompoundTag();
        journal.putInt("version", 1);
        journal.putLong("seed", 0);
        journal.putLong("chunk", pos.toLong());
        journal.putLongArray("positions", new long[0]);
        journal.putLongArray("plan", new long[0]);
        journal.putIntArray("original", new int[0]);
        journal.put("states", new net.minecraft.nbt.ListTag());
        chunk.put("skyforge_trial_water_v1", journal);
        assertTrue(SkyforgeClusterWaterCheckpoint.matches(chunk, pos, 0));
        assertFalse(SkyforgeClusterWaterCheckpoint.matches(chunk, pos, 1));
        journal.putLong("chunk", 0);
        assertFalse(SkyforgeClusterWaterCheckpoint.matches(chunk, pos, 0));
        journal.putLong("chunk", pos.toLong());
        chunk.remove("zPos");
        assertFalse(SkyforgeClusterWaterCheckpoint.matches(chunk, pos, 0));
        chunk.putInt("zPos", 0);
        journal.putInt("version", 2);
        assertFalse(SkyforgeClusterWaterCheckpoint.matches(chunk, pos, 0));
    }

    @Test
    void recoveryRequiresOriginalsAndRejectsChangesOutsideThePlan() {
        var p = new BlockPos(-5, 70, -3);
        var original = java.util.Map.of(p, "rock", p.above(), "rock", p.below(), "rock");
        var targets = Set.of(p, p.above());
        var snapshot = new java.util.HashMap<>(original);
        snapshot.put(p.above(), "water");
        assertEquals(Set.of(p.above()), SkyforgeClusterWaterCheckpoint.applied(
                original, targets, snapshot::get, "water"));
        snapshot.put(p.below(), "water");
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> SkyforgeClusterWaterCheckpoint.applied(original, targets, snapshot::get, "water"));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> SkyforgeClusterWaterCheckpoint.applied(original, Set.of(p.east()), original::get, "water"));
        assertEquals("water", snapshot.get(p.above()));
    }

    @Test
    void waterTrialRejectsMissingRockCarvesAndCrossChunkShells() {
        for (int x = -16; x < 0; x++) for (int z = 0; z < 16; z++) {
            var point = new BlockPos(x, 60, z);
            assertEquals(x > -16 && x < -1 && z > 0 && z < 15, SkyforgeClusterWaterTrial.localFaces(point));
        }
        var p = new BlockPos(-13, 60, -4);
        assertTrue(SkyforgeClusterWaterTrial.enclosed(p, q -> true, Set.of()));
        assertTrue(SkyforgeClusterWaterTrial.enclosed(p.west(), q -> true, Set.of()));
        assertFalse(SkyforgeClusterWaterTrial.enclosed(p.west(), q -> q.getX() >= -16, Set.of()));
        assertFalse(SkyforgeClusterWaterTrial.enclosed(p.south(3), q -> true, Set.of()));
        assertFalse(SkyforgeClusterWaterTrial.enclosed(p, q -> !q.equals(p.below(3)), Set.of()));
        assertFalse(SkyforgeClusterWaterTrial.enclosed(p, q -> true, Set.of(p.above())));
    }

    @Test
    void surveyReuseRequiresSameOrderedCandidatesAndStillChecksLiveDrainage() {
        var pool = new SkyforgeClusterAquifer();
        for (int x = 0; x < 32; x++) {
            pool.water.add(new BlockPos(x, 8, 0));
            pool.head.add(new BlockPos(x, 9, 0));
        }
        var plan = new SkyforgeClusterAquifer.SurveyPlan(pool);
        var cached = plan.resolve(pool);
        org.junit.jupiter.api.Assertions.assertSame(cached, plan.resolve(pool));
        assertEquals(1, cached.pools().size());
        var first = new BlockPos(0, 8, 0);
        pool.water.remove(first);
        pool.water.add(first);
        assertFalse(plan.matches(pool.water));
        pool.water.remove(first);
        pool.water.add(first.west());
        assertFalse(plan.matches(pool.water));
        assertTrue(plan.resolve(pool).pools().isEmpty());
        pool.water.remove(first.west());
        pool.water.add(first);
        var live = new SkyforgeClusterAquifer();
        live.water.addAll(pool.water.stream().sorted(java.util.Comparator.comparingInt(BlockPos::getX)).toList());
        live.head.addAll(pool.head);
        assertTrue(plan.matches(live.water));
        live.seal(Set.of(first.below()), plan.resolve(live));
        assertTrue(live.water.isEmpty());
    }

    @Test
    void vetoAtCeilingRejectsOnlyItsOwnWaterRun() {
        var input = new SkyforgeClusterAquifer();
        var p = new BlockPos(-16, 57, 31);
        input.water.addAll(Set.of(p, p.above(), p.above(4), p.east()));
        input.head.add(p.above(2));
        var reasons = new java.util.HashMap<BlockPos, String>();
        var result = SkyforgeClusterAquiferForecast.replay(input,
                java.util.Map.of(p.above(2), "Host"), reasons);
        assertEquals(Set.of(p.above(4), p.east()), result.water);
        assertTrue(result.head.isEmpty());
        assertEquals("HeadHost", reasons.get(p));
        assertEquals(3, reasons.size());
        assertEquals(4, input.water.size());
    }

    @Test
    void sharedSummitProfilePreservesReferenceIslandsAndShore() {
        assertEquals(220, SkyforgeClusterLandscape.summitProfile(1, 220, 100, 136));
        assertEquals(106, SkyforgeClusterLandscape.summitProfile(7, 106, 100, 136));
        assertEquals(96, SkyforgeClusterLandscape.summitProfile(7, 96, 100, 136));
        assertEquals(164, SkyforgeClusterLandscape.summitProfile(7, 220, 100, 136));
    }

    @Test
    void forecastRequiresTheEntireShellAcrossChunkEdges() {
        var forecast = new SkyforgeClusterAquiferForecast();
        var p = new BlockPos(-16, 70, 15);
        int radius = SkyforgeClusterCave.SHELL;
        for (int x = -radius; x <= radius; x++)
            for (int z = -radius; z <= radius; z++)
                if (Math.abs(x) + Math.abs(z) <= radius && x != radius)
                    forecast.column(p.getX() + x, p.getZ() + z, 70 - radius, 70 + radius);
        assertFalse(forecast.buried(p));
        forecast.column(p.getX() + radius, p.getZ(), 70, 70);
        assertTrue(forecast.buried(p));
        assertFalse(forecast.buried(p.above()));
        assertFalse(forecast.buried(p.below()));
    }

    @Test
    void equalCountsDoNotConcealMovedWater() {
        var result = new java.util.HashMap<String, Long>();
        var p = BlockPos.ZERO;
        SkyforgeClusterAquiferForecast.measure(result, "water", Set.of(p, p.above()), Set.of(p, p.below()));
        assertEquals(java.util.Map.of("waterHits", 1L, "waterExtra", 1L,
                "waterMissed", 1L, "waterPredicted", 2L), result);
    }

    @Test
    void interiorSourceMetricsExcludeEveryExposedFace() {
        var center = new BlockPos(-16, 64, 15);
        var water = new java.util.HashSet<BlockPos>();
        water.add(center);
        for (var d : net.minecraft.core.Direction.values()) water.add(center.relative(d));
        assertTrue(SkyforgeClusterCaveShell.surrounded(center, water));
        for (var d : net.minecraft.core.Direction.values()) {
            water.remove(center.relative(d));
            assertFalse(SkyforgeClusterCaveShell.surrounded(center, water));
            water.add(center.relative(d));
        }
    }

    @Test
    void shellMembershipExpiresWhenEitherInputChanges() {
        var ground = new Object();
        var water = new Object();
        var proof = new SkyforgeClusterHubCaves.ShellProof(ground, water, new java.util.BitSet());
        assertTrue(proof.current(ground, water));
        assertFalse(proof.current(new Object(), water));
        assertFalse(proof.current(ground, new Object()));
        assertFalse(proof.current(water, ground));
    }

    @Test
    void earlyPassagesKeepEveryShellCheckInsideTheirChunk() {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            boolean inside = SkyforgeClusterCave.buffered(new BlockPos(x - 16, 64, z),
                    p -> (p.getX() >> 4) == -1 && (p.getZ() >> 4) == 0);
            assertEquals(inside, SkyforgeClusterEarlyCave.interior(x) && SkyforgeClusterEarlyCave.interior(z));
        }
    }

    @Test
    void detachedPlanKeepsAquiferFirstAndExcludesRejectedWaterFromBiomeVotes() {
        var bed = new BlockPos(0, 64, 0);
        var head = bed.above();
        var dry = bed.east();
        var inputs = java.util.Map.of(0L, new SkyforgeClusterBiomeField.Habitat(
                new byte[]{SkyforgeClusterBiomeField.LUSH}, 64));
        var wet = new java.util.LinkedHashSet<>(java.util.List.of(bed, head));
        var plan = SkyforgeClusterCaveShell.plan(Set.of(dry), Set.of(head), Set.of(bed), wet, Set.of(), inputs);
        assertTrue(plan.sources().get(0));
        assertEquals(1, plan.sources().cardinality());
        assertEquals(java.util.List.of(bed, head, dry), java.util.Arrays.asList(plan.order()));
        assertEquals(Set.of(head, dry), plan.air());
        assertEquals(Set.of(dry), plan.dry());
        assertEquals(Set.of(0L), plan.origins());
        var key = SkyforgeClusterBiomeField.cell(dry);
        assertEquals(3, plan.votes().get(key)[0]);
        var fallback = SkyforgeClusterCaveShell.plan(Set.of(dry), Set.of(), Set.of(), Set.of(), Set.of(), inputs);
        assertEquals(0, fallback.wetCount());
        assertTrue(fallback.sources().isEmpty());
        assertEquals(Set.of(dry), fallback.air());
        assertEquals(1, fallback.votes().get(key)[2]);
    }

    @Test
    void finalDryOpeningRejectsOnlyTheDrainingPoolAfterSurvey() {
        var pool = new SkyforgeClusterAquifer();
        for (int x : new int[]{-16, 16}) for (int i = 0; i < 32; i++) {
            var p = new BlockPos(x + i % 16, 80, i / 16);
            pool.water.add(p);
            pool.head.add(p.above());
        }
        var survey = pool.survey();
        assertEquals(2, survey.join().pools().size());
        var opening = new BlockPos(0, 80, 1);
        var prepared = SkyforgeClusterCaveShell.prepare(new SkyforgeClusterCaveShell(Set.of(opening)),
                pool, survey, Set.of(), java.util.Map.of()).join();
        var plan = prepared.plan();
        assertEquals(64, plan.wetCount());
        assertEquals(32, plan.sources().cardinality());
        assertEquals(32, pool.head.size());
        for (int i = 0; i < plan.wetCount(); i++) {
            var p = plan.order()[i];
            assertTrue(p.getX() >= 16);
            assertEquals(p.getY() == 80, plan.sources().get(i));
        }
        assertEquals(opening, plan.order()[64]);
        assertFalse(plan.sources().get(64));
    }

    @Test
    void earlyAirRemainsInHabitatButNeverInTheLateJournal() {
        var left = new BlockPos(-1, 64, 0);
        var right = left.east();
        var late = right.east();
        var bed = late.east();
        var dry = Set.of(left, right, late);
        var early = Set.of(left, right);
        var inputs = java.util.Map.of(0L, new SkyforgeClusterBiomeField.Habitat(
                new byte[]{SkyforgeClusterBiomeField.LUSH}, 64));
        var plan = SkyforgeClusterCaveShell.plan(dry, Set.of(), Set.of(bed), Set.of(bed), early, inputs);
        assertEquals(java.util.List.of(bed, late), java.util.Arrays.asList(plan.order()));
        assertEquals(2, plan.preCarved().size());
        assertEquals(java.util.List.of(right), plan.preCarved().get(0L));
        assertEquals(dry, plan.air());
        var fallback = SkyforgeClusterCaveShell.plan(dry, Set.of(), Set.of(), Set.of(), early, inputs);
        assertEquals(java.util.List.of(late), java.util.Arrays.asList(fallback.order()));
        assertEquals(2, fallback.votes().get(SkyforgeClusterBiomeField.cell(right))[2]);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () ->
                SkyforgeClusterCaveShell.plan(dry, Set.of(), Set.of(), Set.of(), Set.of(bed), inputs));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () ->
                SkyforgeClusterCaveShell.plan(dry, early, Set.of(), early, early, inputs));
    }

    @Test
    void slicedShellMatchesEveryOriginalBufferAcrossSeamsAndDisconnectedPockets() {
        var random = new java.util.Random(1629L);
        for (int round = 0; round < 16; round++) {
            var cells = new java.util.LinkedHashSet<BlockPos>();
            for (int i = 0; i < round * 8; i++)
                cells.add(new BlockPos(random.nextInt(12) - 6, random.nextInt(9) - 4, 12 + random.nextInt(10)));
            if (round > 0) cells.add(new BlockPos(-32, -10, 32));
            var expected = new java.util.HashSet<BlockPos>();
            for (var p : cells) SkyforgeClusterCave.buffered(p, q -> {
                expected.add(q);
                return true;
            });
            expected.removeAll(cells);
            var faces = new java.util.HashSet<BlockPos>();
            for (var p : expected) for (var side : net.minecraft.core.Direction.values())
                if (cells.contains(p.relative(side))) faces.add(p);
            for (int budget : new int[]{1, 17, 256, Integer.MAX_VALUE}) {
                var plan = new SkyforgeClusterCaveShell(cells);
                int remaining = expected.size() + cells.size();
                while (!plan.advance(budget)) assertTrue(remaining-- > 0);
                assertEquals(expected, plan.positions());
                var batched = new java.util.HashSet<BlockPos>();
                plan.batches().forEach((key, positions) -> {
                    for (var p : positions) {
                        assertEquals(key.longValue(), new net.minecraft.world.level.ChunkPos(p).toLong());
                        assertTrue(batched.add(p));
                    }
                });
                assertEquals(expected, batched);
                assertEquals(faces.size(), plan.faces().size());
                assertEquals(faces, Set.copyOf(plan.faces()));
            }
        }
    }

    @Test
    void passageMasksPreserveOverlappingSectionsAndNegativeCoordinates() {
        var a = new BlockPos(-1, -1, 15);
        var b = a.below(15);
        var c = a.east();
        var mask = new SkyforgeClusterCaveShell.Protection(Set.of(a, c));
        mask.absorb(new SkyforgeClusterCaveShell.Protection(Set.of(b, a.south())));
        var expected = Set.of(a, b, c, a.south());
        for (var p : BlockPos.betweenClosed(-17, -17, -1, 16, 16, 31))
            assertEquals(expected.contains(p), mask.contains(p));
    }

    @Test
    void variableLedgesKeepBothDirectionsAndLandingSupport() {
        for (int sign : new int[]{-1, 1}) {
            for (int dz : new int[]{0, 9, 18, 24}) {
                var mouth = new BlockPos(0, 100, 0);
                var landing = new BlockPos(sign * (44 - dz), 71, dz);
                var c = SkyforgeClusterSlopeSearch.candidate((x,z) -> 100 + Math.abs(x) + Math.abs(z),
                        mouth, landing, landing.south());
                for (int radius : new int[]{2, 3}) {
                    var air = new java.util.HashSet<>(SkyforgeClusterSlopeSearch.relief(c, radius));
                    assertFalse(air.equals(SkyforgeClusterSlopeSearch.shape(c)));
                    assertEquals(air, SkyforgeClusterSlopeSearch.relief(c, radius));
                    assertFalse(air.contains(mouth.below()));
                    assertFalse(air.contains(landing.below()));
                    air.add(landing);
                    air.add(landing.above());
                    assertTrue(SkyforgeClusterCaveRoute.distance(air, mouth, landing) >= 44);
                    assertTrue(SkyforgeClusterCaveRoute.distance(air, landing, mouth) >= 44);
                }
            }
        }
    }

    @Test
    void levelsTheTurnWithoutChangingTotalDrop() {
        var line = new java.util.ArrayList<BlockPos>();
        for (int i = 0; i < 24; i++) {
            line.add(new BlockPos(Math.min(i, 11), 100 - i * 2 / 3, Math.max(0, i - 11)));
        }
        var original = java.util.List.copyOf(line);
        SkyforgeClusterSlopeSearch.settleTurns(line);
        assertEquals(original.getFirst(), line.getFirst());
        assertEquals(original.getLast(), line.getLast());
        assertEquals(line.get(10).getY(), line.get(12).getY());
        for (int i = 1; i < line.size(); i++) {
            int drop = line.get(i - 1).getY() - line.get(i).getY();
            assertTrue(drop == 0 || drop == 1);
        }
    }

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
