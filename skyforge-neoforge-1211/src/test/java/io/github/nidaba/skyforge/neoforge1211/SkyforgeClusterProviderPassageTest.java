package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

final class SkyforgeClusterProviderPassageTest {
    @Test
    void buriedMantleKeepsFourSurfaceLayersAtAnyElevation() {
        for (int top : new int[] {-18, 0, 251}) {
            org.junit.jupiter.api.Assertions.assertFalse(SkyforgeClusterHubCaves.deepSoil(top, top - 3));
            assertTrue(SkyforgeClusterHubCaves.deepSoil(top, top - 4));
        }
    }

    @Test
    void mixedSurfaceShellUsesOneDecisionAcrossTheQuart() {
        for (int top = -16; top <= 16; top++) {
            int floor = (top - 7) & ~3;
            for (int y = floor; y < floor + 4; y++)
                assertTrue(SkyforgeClusterBiomeField.surfaceCell(top, y));
            org.junit.jupiter.api.Assertions.assertFalse(SkyforgeClusterBiomeField.surfaceCell(top, floor - 1));
        }
    }

    @Test
    void terracesCrossNegativeChunkEdgesAndRespectVerticalLimits() {
        var wet = new BlockPos(-4, 0, -1);
        var nearby = SkyforgeClusterClimate.distances(java.util.Set.of(wet.asLong(), wet.west().asLong()));
        assertEquals(36, nearby.get(wet.east(6).asLong()));
        assertEquals(37, nearby.get(wet.east(6).north().asLong()));
        org.junit.jupiter.api.Assertions.assertFalse(nearby.containsKey(wet.east(8).asLong()));
        var taiga = net.minecraft.world.level.biome.Biomes.TAIGA;
        var bank = new SkyforgeClusterClimate.Site(0, 0, 0, 1);
        var dry = new SkyforgeClusterClimate.Site(0, 0, 0, 0);
        assertEquals(taiga, bank.select(taiga, 5));
        assertEquals(taiga, dry.select(taiga, 10));
        assertEquals(net.minecraft.world.level.biome.Biomes.BIRCH_FOREST, bank.select(taiga, 10));
        assertEquals(net.minecraft.world.level.biome.Biomes.MEADOW, dry.select(taiga, 36));
    }

    @Test
    void mixedChunkPreservesOrderAndMultiplicityWithoutDoublingSharedGrass() {
        var meadow = java.util.List.of("grass", "flowers", "grass", "tree");
        var grove = java.util.List.of("grass", "petals", "grass", "grass", "cherry");
        assertEquals(java.util.List.of("grass", "flowers", "grass", "tree", "petals", "grass", "cherry"),
                SkyforgeSurfaceBiomePalette.union(meadow, grove));
        assertEquals(meadow, SkyforgeSurfaceBiomePalette.union(meadow, meadow));
    }

    @Test
    void drySurfaceExcludesUndergroundAndUnrelatedPalettes() {
        var meadow = net.minecraft.world.level.biome.Biomes.MEADOW;
        var grove = net.minecraft.world.level.biome.Biomes.CHERRY_GROVE;
        assertTrue(SkyforgeClusterSurfaceReads.allowed(meadow, grove));
        assertTrue(SkyforgeClusterSurfaceReads.allowed(meadow, meadow));
        org.junit.jupiter.api.Assertions.assertFalse(SkyforgeClusterSurfaceReads.allowed(
                meadow, net.minecraft.world.level.biome.Biomes.DRIPSTONE_CAVES));
        org.junit.jupiter.api.Assertions.assertFalse(SkyforgeClusterSurfaceReads.allowed(
                net.minecraft.world.level.biome.Biomes.TAIGA, grove));
    }

    @Test
    void warmthMoistureAndExposureShiftTheSameUplandBoundary() {
        var meadow = net.minecraft.world.level.biome.Biomes.MEADOW;
        var forest = net.minecraft.world.level.biome.Biomes.FOREST;
        var grove = net.minecraft.world.level.biome.Biomes.CHERRY_GROVE;
        assertEquals(meadow, new SkyforgeClusterClimate.Site(0, 0, 0, 0).select(meadow, 14));
        assertEquals(grove, new SkyforgeClusterClimate.Site(1, 0, 0, 0).select(meadow, 14));
        assertEquals(grove, new SkyforgeClusterClimate.Site(0, 1, 0, 0).select(meadow, 14));
        assertEquals(meadow, new SkyforgeClusterClimate.Site(0, 1, 1, 0).select(meadow, 14));
        assertEquals(forest, new SkyforgeClusterClimate.Site(1, 1, 0, 1).select(forest, 30));
    }

    @Test
    void isolatedFormationIsDiscardedButConnectedCrossChunkRockIsKept() {
        var base = new BlockPos(15, 40, -1);
        var free = base.above(6);
        var solids = java.util.Set.of(base, base.east(), free, free.north());
        assertEquals(java.util.Set.of(free, free.north()),
                SkyforgeClusterInteriorRecipes.unsupported(solids, base.below()::equals));
    }

    @Test
    void tipDoesNotBecomeAWalkableFloor() {
        var tip = new BlockPos(0, 4, 0);
        assertEquals(SkyforgeClusterCaveRoute.EMPTY, SkyforgeClusterCaveRoute.best(
                java.util.Set.of(tip.above(), tip.above(2)), java.util.Set.of(tip)));
    }

    @Test
    void geologyUpdatesGroupByActualDestinationAndDeduplicateMutablePositions() {
        var sections = new java.util.HashMap<net.minecraft.core.SectionPos, it.unimi.dsi.fastutil.shorts.ShortOpenHashSet>();
        var cursor = new BlockPos.MutableBlockPos(-1, -1, -1);
        SkyforgeClusterGeologySync.include(sections, cursor);
        SkyforgeClusterGeologySync.include(sections, cursor);
        SkyforgeClusterGeologySync.include(sections, cursor.set(0, -1, -1));
        SkyforgeClusterGeologySync.include(sections, cursor.set(0, 0, -1));
        assertEquals(3, sections.size());
        var negative = sections.get(net.minecraft.core.SectionPos.of(-1, -1, -1));
        assertEquals(1, negative.size());
        assertTrue(negative.contains((short) 4095));
    }
    @Test
    void lushPatchPrefersBroadFloorWithHeadroomAcrossChunkEdge() {
        var air = new LinkedHashSet<BlockPos>();
        var rock = new LinkedHashSet<BlockPos>();
        var center = new BlockPos(-16, 150, 0);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            var p = center.offset(x, 0, z);
            air.add(p);
            air.add(p.above());
            rock.add(p.below());
        }
        assertEquals(center, SkyforgeClusterLushPatch.anchor(air, rock, net.minecraft.core.Direction.DOWN));
        assertTrue(SkyforgeClusterLushPatch.anchor(air, rock, net.minecraft.core.Direction.UP) == null);
        air.remove(center.above());
        assertTrue(!center.equals(SkyforgeClusterLushPatch.anchor(air, rock, net.minecraft.core.Direction.DOWN)));
    }

    @Test
    void mixedCaveQuartsRequireLocalMajorityAndRespectNegativeCoordinates() {
        assertEquals(new BlockPos(-1, -2, 1), BlockPos.of(
                SkyforgeClusterBiomeField.cell(new BlockPos(-1, -5, 7))));
        assertTrue(SkyforgeClusterBiomeField.choose(2, 2, 4) == null);
        assertTrue(SkyforgeClusterBiomeField.choose(3, 0, 3) == null);
        assertEquals(net.minecraft.world.level.biome.Biomes.LUSH_CAVES, SkyforgeClusterBiomeField.choose(4, 1, 7));
        assertEquals(net.minecraft.world.level.biome.Biomes.DRIPSTONE_CAVES, SkyforgeClusterBiomeField.choose(1, 6, 8));
    }
    @Test
    void caveHabitatFollowsTranslatedSourceQuartAcrossNegativeCoordinates() {
        var sample = new SkyforgeClusterProviderCaveSurvey.Sample(new ChunkPos(2, -8), -64);
        sample.habitats = new byte[32];
        sample.habitats[31] = 5;
        assertEquals(5, SkyforgeClusterCaveHabitat.lookup(sample, new BlockPos(-1, 141, -4), 201));
        assertEquals(0, SkyforgeClusterCaveHabitat.lookup(sample, new BlockPos(-1, 140, -4), 201));
        assertEquals(0, SkyforgeClusterCaveHabitat.lookup(sample, new BlockPos(-1, 145, -4), 201));
        assertEquals(0, SkyforgeClusterCaveHabitat.lookup(sample, new BlockPos(-5, 141, -4), 201));
    }
    @Test
    void providerWaterAndHeadroomTravelTogetherUnlessTheyDrainIntoDryPassages() {
        var sample = new SkyforgeClusterProviderCaveSurvey.Sample(new ChunkPos(2, 3), -64);
        var pool = new SkyforgeClusterAquifer();
        for (int i = 0; i < 32; i++) {
            sample.rock.set(i);
            sample.waterSources.set(i + 256);
            sample.dry.set(i + 512);
            sample.rock.set(i + 768);
            pool.collect(sample, new ChunkPos(-1, 0), i, 200, p -> true);
        }
        pool.seal(java.util.Set.of());
        assertEquals(32, pool.water.size());
        assertTrue(pool.head.contains(new BlockPos(-1, 138, 1)));
        pool.seal(java.util.Set.of(new BlockPos(0, 137, 1)));
        assertTrue(pool.water.isEmpty());
        assertTrue(pool.head.isEmpty());
    }

    @Test
    void sourceCarversUseLocalColumnsAndIslandDatumAndRespectVeto() {
        var sample = new SkyforgeClusterProviderCaveSurvey.Sample(new ChunkPos(3, 4), -64);
        sample.carved.set(255 + 256 * 3);
        sample.carved.set(255 + 256 * 4);
        var cuts = new LinkedHashSet<BlockPos>();
        SkyforgeClusterSourceCarvers.collect(sample, new ChunkPos(-2, -1), 200, p -> p.getY() < 140, cuts);
        assertEquals(java.util.Set.of(new BlockPos(-17, 139, -1)), cuts);
    }

    @Test
    void earlyCarversKeepSpawnClearAndDeferUnprovenCrossChunkConnections() {
        assertTrue(!SkyforgeClusterSourceCarvers.outsideSpawn(new BlockPos(-12, 80, 12)));
        assertTrue(SkyforgeClusterSourceCarvers.outsideSpawn(new BlockPos(13, 80, 12)));
        var cuts = new LinkedHashSet<BlockPos>();
        for (int y = 0; y < 32; y++) cuts.add(new BlockPos(32, y, 0));
        for (int y = 0; y < 31; y++) cuts.add(new BlockPos(47, y, 0));
        var early = new LinkedHashSet<BlockPos>();
        SkyforgeClusterSourceCarvers.integrate(early, new LinkedHashSet<>(cuts), null);
        assertEquals(32, early.size());
        cuts.add(new BlockPos(48, 0, 0));
        var complete = new LinkedHashSet<BlockPos>();
        SkyforgeClusterSourceCarvers.integrate(complete, cuts, null);
        assertEquals(64, complete.size());
        assertTrue(complete.containsAll(early));
    }

    @Test
    void shortLinkJoinsChambersAcrossChunkBoundaryButSolitaryCutIsRejected() {
        var air = new LinkedHashSet<BlockPos>();
        for (int x = -16; x <= 48; x++) if (x != 16) air.add(new BlockPos(x, 8, 0));
        var cuts = new LinkedHashSet<>(java.util.List.of(new BlockPos(16, 8, 0), new BlockPos(90, 8, 0)));
        assertEquals(2, SkyforgeClusterHubCaves.systems(air));
        SkyforgeClusterSourceCarvers.integrate(air, cuts, null);
        assertEquals(65, air.size());
        assertEquals(1, SkyforgeClusterHubCaves.systems(air));
    }

    @Test
    void nativeRockFeaturesExcludeSoilAndLooseSediment() {
        for (var path : java.util.List.of("ore_granite_upper", "ore_diorite_lower", "ore_andesite_upper",
                "ore_tuff", "ore_iron_small")) assertTrue(SkyforgeClusterOres.admits(path));
        for (var path : java.util.List.of("ore_dirt", "ore_gravel", "ore_granitefake"))
            assertTrue(!SkyforgeClusterOres.admits(path));
    }

    @Test
    void fallbackTracksSourceElevationAcrossIslandAltitudes() {
        int mixed = 0;
        for (int x = -32; x < 32; x++) {
            assertTrue(SkyforgeClusterGeology.deepFallback(0, x, -16));
            assertTrue(!SkyforgeClusterGeology.deepFallback(8, x, -16));
            if (SkyforgeClusterGeology.deepFallback(4, x, -16)) mixed++;
        }
        assertTrue(mixed > 0 && mixed < 64);
    }

    @Test
    void transferOnlyReplacesInteriorHostsAndKeepsOriginalCaveEligibility() {
        var chunk = MinecraftTestChunkFactory.protoChunk(new ChunkPos(-1, 0));
        var blocks = net.minecraft.world.level.block.Blocks.COPPER_ORE;
        for (int x = -16; x < -11; x++)
            chunk.setBlockState(new BlockPos(x, 64, 0), blocks.defaultBlockState(), false);
        chunk.setBlockState(new BlockPos(-11, 64, 0),
                net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), false);
        var data = SkyforgeClusterGeology.capture(chunk, 64, 1);
        var keys = new net.minecraft.resources.ResourceLocation[16 * 256];
        java.util.Arrays.fill(keys, SkyforgeMinecraftBlockPalette.STONE);
        keys[1] = SkyforgeMinecraftBlockPalette.DEEPSLATE;
        keys[3] = SkyforgeMinecraftBlockPalette.AIR;
        for (int y = 8; y < 16; y++) keys[y * 256 + 4] = SkyforgeMinecraftBlockPalette.AIR;
        var terrain = new MinecraftChunkMaterialization(new ChunkPos(2, 0), 164, 16, keys, 1);
        var interior = new java.util.BitSet();
        interior.set(0, 6);
        interior.clear(2);
        var result = data.apply(terrain, interior, 100);
        assertTrue(result.hosts().oreHosts().get(2));
        assertTrue(!result.hosts().oreHosts().get(3));
        assertTrue(!result.hosts().oreHosts().get(0));
        assertEquals(2, result.hosts().changes());
        assertTrue(result.hosts().wasStone(0, blocks.defaultBlockState()));
        assertTrue(!result.hosts().wasStone(1, blocks.defaultBlockState()));
        for (int i = 0; i < 2; i++)
            assertEquals("copper_ore", result.terrain().blockKeyAtLinearIndex(i).getPath());
        for (int i = 2; i < keys.length; i++) assertEquals(keys[i], result.terrain().blockKeyAtLinearIndex(i));
        assertEquals(SkyforgeMinecraftBlockPalette.STONE, terrain.blockKeyAtLinearIndex(0));
    }

    @Test
    void geologyUsesTheSameTranslationAsNegativeSourceCaveLayers() {
        int shift = 170 - 62;
        assertEquals(255, SkyforgeClusterGeology.index(-17, 44, -1, shift, -64, 384 * 256));
        assertEquals(64 * 256, SkyforgeClusterGeology.index(-16, 108, 0, shift, -64, 384 * 256));
        assertEquals(-1, SkyforgeClusterGeology.index(0, 43, 0, shift, -64, 384 * 256));
        assertEquals(-1, SkyforgeClusterGeology.index(0, 428, 0, shift, -64, 384 * 256));
    }

    @Test
    void daylightRequiresARealWalkBelowCover() {
        var tunnel = new LinkedHashSet<BlockPos>();
        for (int x = 0; x <= 32; x++) {
            tunnel.add(new BlockPos(x, 0, 0));
            tunnel.add(new BlockPos(x, 1, 0));
        }
        var sky = java.util.Set.of(BlockPos.ZERO, new BlockPos(1, 0, 0));
        assertEquals(31, SkyforgeClusterDaylight.find(tunnel, sky).steps());
        tunnel.remove(new BlockPos(7, 1, 0));
        org.junit.jupiter.api.Assertions.assertNull(SkyforgeClusterDaylight.find(tunnel, sky));
    }

    @Test
    void rigidTranslationPreservesDryRunAcrossNegativeCoordinates() {
        var sample = new SkyforgeClusterProviderCaveSurvey.Sample(new ChunkPos(7, 3), -64);
        sample.visit(255, 4, false, false, false);
        for (int y = 3; y >= 1; y--) sample.visit(255, y, true, false, false);
        sample.visit(255, 0, false, false, false);
        var out = new LinkedHashSet<BlockPos>();
        SkyforgeClusterProviderPassage.collect(sample, new ChunkPos(-2, -1), 255, 90, p -> true, out);
        assertEquals(java.util.Set.of(new BlockPos(-17, 91, -1), new BlockPos(-17, 92, -1),
                new BlockPos(-17, 93, -1)), out);
    }

    @Test
    void shaftsAndNarrowConnectionsSurviveWithoutWalkableFloorsOrSystemQuota() {
        var networks = new SkyforgeClusterHubCaves.Networks();
        for (int x = 0; x < 12; x += 2) {
            var shaft = new LinkedHashSet<BlockPos>();
            for (int y = 0; y < 50; y++) shaft.add(new BlockPos(x, y, 0));
            networks.consider(shaft);
        }
        networks.consider(java.util.Set.of(new BlockPos(20, 0, 0)));
        assertEquals(300, networks.select().size());
        assertEquals(6, SkyforgeClusterHubCaves.systems(networks.select()));
        var sample = new SkyforgeClusterProviderCaveSurvey.Sample(new ChunkPos(0, 0), 0);
        sample.visit(1, 2, false, false, false);
        sample.visit(1, 1, true, false, false);
        sample.visit(1, 0, false, false, false);
        SkyforgeClusterProviderPassage.collectVolume(sample, sample.pos, 1, 0, p -> true, networks.select());
        assertEquals(5, SkyforgeClusterHubCaves.systems(networks.select()));
    }

    @Test
    void keepsLongNativePassagesAndSeparateNeighboursWithoutInventingLinks() {
        var networks = new SkyforgeClusterHubCaves.Networks();
        var expected = new LinkedHashSet<BlockPos>();
        for (int z : new int[]{0, 24}) {
            var air = new LinkedHashSet<BlockPos>();
            for (int x = 0; x < 100; x++)
                for (int y = 0; y < 10; y++) air.add(new BlockPos(x, y, z));
            networks.consider(air);
            expected.addAll(air);
        }
        var selected = networks.select();
        assertEquals(expected, selected);
        assertEquals(2, SkyforgeClusterHubCaves.systems(selected));
        assertEquals(99, SkyforgeClusterCaveRoute.best(selected).span());
    }

    @Test
    void rejectsFluidFloorsAndPartialColumns() {
        var sample = new SkyforgeClusterProviderCaveSurvey.Sample(new ChunkPos(0, 0), -64);
        var out = new LinkedHashSet<BlockPos>();
        for (int i = 0; i < 3; i++) {
            sample.visit(i, 4, false, false, false);
            for (int y = 3; y >= 1; y--) sample.visit(i, y, true, false, false);
            sample.visit(i, 0, false, i == 0, false);
            SkyforgeClusterProviderPassage.collect(sample, i, 200,
                    p -> p.getX() != 1 || p.getY() != 201, out);
        }
        assertEquals(3, out.size());
        assertTrue(out.stream().allMatch(p -> p.getX() == 2));
    }

    @Test
    void boundedPatchDoesNotSplitVerticalRunsOrBridgeGaps() {
        var air = new LinkedHashSet<BlockPos>();
        for (int x = 0; x < 160; x++) {
            for (int y = 0; y < 5; y++) air.add(new BlockPos(x, y, 0));
        }
        air.add(new BlockPos(190, 0, 0));
        assertEquals(765, SkyforgeClusterProviderPassage.take(air).size());
        assertEquals(35, SkyforgeClusterProviderPassage.take(air).size());
        assertEquals(1, air.size());
    }
}
