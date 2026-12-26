package io.github.nidaba.skyforge.neoforge1211;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.nidaba.skyforge.model.skyisland.SkyBiomeCatalog;
import io.github.nidaba.skyforge.world.SkyIslandTerrainProfile;
import org.junit.jupiter.api.Test;

final class SkyforgeAlphaClusterCatalogTest {
    @Test
    void additionalRegionSeedsVaryOnlyTheThreeEasternMembers() {
        long seed = SkyforgeNeoForge1211DevRuntime.ROOT_SEED;
        var control = SkyforgeAlphaClusterCatalog.regionalPair(seed);
        for (long other : new long[] {seed + 1, 0L, -19L, Long.MIN_VALUE}) {
            var trial = SkyforgeAlphaClusterCatalog.regionalPair(seed, other);
            assertEquals(8, trial.volumeCount());
            for (int i = 0; i < 8; i++) {
                var member = trial.volumes().get(i);
                var original = control.volumes().get(i);
                assertEquals(java.util.List.of(member), trial.query(member.bounds()));
                if (i < 5) {
                    assertEquals(original.id(), member.id());
                    assertEquals(original.bounds(), member.bounds());
                } else {
                    assertNotEquals(original.id().geometrySeed(), member.id().geometrySeed());
                    assertNotEquals(original.bounds(), member.bounds());
                }
            }
        }
    }

    @Test
    void regionalPairPreservesOriginAndPlansIndependentEasternIslands() {
        long seed = SkyforgeNeoForge1211DevRuntime.ROOT_SEED;
        var pair = SkyforgeAlphaClusterCatalog.regionalPair(seed);
        var original = SkyforgeAlphaClusterCatalog.naturalCluster(seed);
        var repeated = SkyforgeAlphaClusterCatalog.regionalPair(seed);
        assertNotEquals(SkyforgeAlphaClusterCatalog.easternRegion(seed), SkyforgeAlphaClusterCatalog.easternRegion(seed + 1));
        assertEquals(8, pair.volumeCount());
        for (int i = 0; i < 8; i++) {
            var volume = pair.volumes().get(i);
            var reference = original.volumes().get(SkyforgeClusterSummits.profileOrdinal(i));
            assertEquals(i, volume.id().groupOrdinal());
            assertEquals(repeated.volumes().get(i).id(), volume.id());
            assertEquals(repeated.volumes().get(i).bounds(), volume.bounds());
            assertEquals(java.util.List.of(volume), pair.query(volume.bounds()));
            if (i < 5) {
                assertEquals(reference.id(), volume.id());
                assertEquals(reference.bounds(), volume.bounds());
            } else {
                assertNotEquals(reference.id(), volume.id());
                assertNotEquals(reference.id().geometrySeed(), volume.id().geometrySeed());
                assertTrue(volume.bounds().minimumX() > 1600);
            }
        }
    }

    @Test
    void naturalClusterReservesDisjointChunksAndAnOriginAnchor() {
        long seed = SkyforgeNeoForge1211DevRuntime.ROOT_SEED;
        var cluster = SkyforgeAlphaClusterCatalog.naturalCluster(seed);
        var repeated = SkyforgeAlphaClusterCatalog.naturalCluster(seed);
        assertEquals(5, cluster.volumeCount());
        var adapter = new SkyforgeNeoForge1211ChunkAdapter(cluster, SkyIslandTerrainProfile.reference(),
                new SkyforgeMinecraftBlockPalette());
        assertTrue(adapter.firstFreeHeight(cluster.volumes().getFirst().id(), 0, 0, -64, 640).isPresent());
        var levels = new java.util.HashSet<Long>();
        for (int i = 0; i < 5; i++) {
            var volume = cluster.volumes().get(i);
            var a = volume.bounds();
            assertEquals(i, volume.id().groupOrdinal());
            assertEquals(a, repeated.volumes().get(i).bounds());
            var d = volume.compiledVolume().descriptor();
            levels.add(Math.round(d.suspensionElevation()));
            assertTrue(Math.abs(SkyforgeClusterSummits.aligned(d.centerX()) - d.centerX()) <= 8);
            assertTrue(Math.abs(SkyforgeClusterSummits.aligned(d.centerZ()) - d.centerZ()) <= 8);
            for (int j = 0; j < i; j++) {
                var b = cluster.volumes().get(j).bounds();
                assertTrue(Math.floor(a.maximumX() / 16) < Math.floor(b.minimumX() / 16)
                        || Math.floor(b.maximumX() / 16) < Math.floor(a.minimumX() / 16)
                        || Math.floor(a.maximumZ() / 16) < Math.floor(b.minimumZ() / 16)
                        || Math.floor(b.maximumZ() / 16) < Math.floor(a.minimumZ() / 16), "overlap " + i + "/" + j);
            }
        }
        assertTrue(levels.size() >= 3);
    }

    @Test
    void scaleReviewSelectsDistinctNativeReliefWithinOneSurvey() {
        var catalog = SkyforgeAlphaClusterCatalog.summitComparison(592850352L);
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        java.util.function.IntBinaryOperator terrain = (x, z) -> {
            calls.incrementAndGet();
            // A perfect-height peak surrounded by deep water would overflow
            // the saved mask. It must lose before the fine probes.
            if (Math.abs(x) <= 160 && Math.abs(z - 624) <= 160)
                return x == 0 && z == 624 ? 134 : 42;
            int distance = Math.abs(z - 96);
            if (z < -384) return 134; // Same height as alpine, without foothills.
            return Math.max(74, Math.max(92 - Math.abs(x + 480) / 2,
                    Math.max(116 - Math.abs(x) / 2, 134 - Math.abs(x - 480) / 2)) - distance / 2);
        };
        var selection = SkyforgeClusterSummits.search(62, terrain);
        assertEquals(1705, calls.get());
        assertEquals(selection, SkyforgeClusterSummits.search(62, terrain));
        assertEquals(new SkyforgeClusterSummits.Site(-480, 96, 92), selection.hills());
        assertEquals(new SkyforgeClusterSummits.Site(0, 96, 116), selection.highlands());
        assertEquals(new SkyforgeClusterSummits.Site(480, 96, 134), selection.alpine());
        assertEquals(74, selection.plain().height());
        int[] radii = {104, 104, 64, 104, 160};
        for (int i = 0; i < 5; i++) {
            var d = catalog.volumes().get(i).compiledVolume().descriptor();
            assertEquals(i * 512.0, d.centerX(), 1e-9);
            assertEquals(224, d.suspensionElevation(), 1e-9);
            assertEquals(radii[i], d.nominalRadius(), 1e-9);
            if (i >= 2) assertEquals(new net.minecraft.world.level.ChunkPos((i - 3) * 30 - 1, 7),
                    selection.source(new net.minecraft.world.level.ChunkPos(i * 32 - 1, 1), i));
        }
        assertEquals(72, SkyforgeClusterSummits.profile(175, 175));
        assertEquals(-5, SkyforgeClusterSummits.profile(-5, 175));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> SkyforgeClusterSummits.search(62, (x, z) -> 63));
    }

    @Test
    void expansionPreservesThePairAndSeparatesAllFiveMembersAcrossSeeds() {
        for (long seed : new long[]{0x534b59464f524745L, 1, 42, -17}) {
            var pair = SkyforgeAlphaClusterCatalog.compile(seed);
            var expanded = SkyforgeAlphaClusterCatalog.expanded(seed);
            assertEquals(5, expanded.volumeCount());
            for (int i = 0; i < 5; i++) {
                var v = expanded.volumes().get(i);
                assertEquals(i * 392.0, v.compiledVolume().descriptor().centerX(), 1e-9);
                if (i < 2) {
                    assertEquals(pair.volumes().get(i).id(), v.id());
                    assertEquals(pair.volumes().get(i).bounds(), v.bounds());
                }
                if (i > 0) assertTrue(expanded.volumes().get(i - 1).bounds().maximumX() < v.bounds().minimumX());
            }
        }
    }
    @Test
    void compilesARepeatableHierarchicalMassifBasinClusterWithAnAdmittedOriginSpawn() {
        var first = SkyforgeAlphaClusterCatalog.compile(0x534b59464f524745L);
        var repeated = SkyforgeAlphaClusterCatalog.compile(0x534b59464f524745L);

        assertEquals(2, first.volumeCount());
        assertEquals(
                first.volumes().stream().map(volume -> volume.id().path()).toList(),
                repeated.volumes().stream().map(volume -> volume.id().path()).toList());
        assertEquals("sf-imp-1526-massif-anchor", first.volumes().get(0).id().groupIdentifier());
        assertEquals(0, first.volumes().get(0).id().groupOrdinal());
        assertEquals(0, first.volumes().get(0).id().memberOrdinal());
        assertEquals("sf-imp-1526-basin-satellite", first.volumes().get(1).id().groupIdentifier());
        assertEquals(1, first.volumes().get(1).id().groupOrdinal());
        assertEquals(0, first.volumes().get(1).id().memberOrdinal());
        var firstMember = first.volumes().get(0).compiledVolume().descriptor();
        var secondMember = first.volumes().get(1).compiledVolume().descriptor();
        assertEquals(0.0, firstMember.centerX(), 1.0e-9);
        assertEquals(0.0, firstMember.centerZ(), 1.0e-9);
        assertEquals(392.0, secondMember.centerX(), 1.0e-9);
        assertEquals(0.0, secondMember.centerZ(), 1.0e-9);
        assertNotEquals(firstMember.suspensionElevation(), secondMember.suspensionElevation());
        double dx = firstMember.centerX() - secondMember.centerX();
        double dz = firstMember.centerZ() - secondMember.centerZ();
        assertTrue(Math.hypot(dx, dz) >= 392.0);

        var adapter = new SkyforgeNeoForge1211ChunkAdapter(
                first,
                SkyIslandTerrainProfile.reference(),
                new SkyforgeMinecraftBlockPalette());
        assertTrue(adapter.firstFreeHeight(first.volumes().get(0).id(), 0, 0, -64, 640).isPresent(),
                "Minecraft's origin spawn column must be on the anchor island");
    }

    @Test
    void changesGeometryWhenTheRootSeedChangesButPreservesClusterIdentity() {
        var first = SkyforgeAlphaClusterCatalog.compile(0x534b59464f524745L);
        var changed = SkyforgeAlphaClusterCatalog.compile(0x534b59464f524746L);

        assertEquals(2, changed.volumeCount());
        assertEquals("sf-imp-1526-massif-anchor", changed.volumes().get(0).id().groupIdentifier());
        assertNotEquals(
                first.volumes().stream().map(volume -> volume.id().path()).toList(),
                changed.volumes().stream().map(volume -> volume.id().path()).toList());
    }

    @Test
    void compilesSkyBiomeShelterRegionsFromTheSameClusterCatalog() {
        var catalog = SkyforgeAlphaClusterCatalog.compile(0x534b59464f524745L);
        var field = new io.github.nidaba.skyforge.world.SkyBiomeSpatialFieldCompiler().compile(
                991L,
                new io.github.nidaba.skyforge.world.WorldBounds(-640.0, 640.0, 0.0, 512.0, -640.0, 640.0),
                catalog,
                java.util.List.of(),
                48.0);

        assertEquals(2, field.zones().stream()
                .filter(zone -> zone.assignment().skyBiomeId().equals(SkyBiomeCatalog.ISLAND_LEE_ID))
                .count());
        for (var volume : catalog.volumes()) {
            var descriptor = volume.compiledVolume().descriptor();
            assertEquals(
                    SkyBiomeCatalog.ISLAND_LEE_ID,
                    field.resolve(
                                    descriptor.centerX(),
                                    descriptor.suspensionElevation(),
                                    descriptor.centerZ())
                            .skyBiomeId());
        }
    }
}
