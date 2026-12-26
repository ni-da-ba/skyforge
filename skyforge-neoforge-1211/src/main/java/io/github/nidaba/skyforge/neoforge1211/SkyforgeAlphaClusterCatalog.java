package io.github.nidaba.skyforge.neoforge1211;

import io.github.nidaba.skyforge.model.skyisland.SkyIslandVolumeDescriptor;
import io.github.nidaba.skyforge.recipes.skyisland.MorphologyFamily;
import io.github.nidaba.skyforge.recipes.skyisland.SkyIslandMorphologyProviders;
import io.github.nidaba.skyforge.recipes.skyisland.archipelago.SkyIslandArchipelagoLayout;
import io.github.nidaba.skyforge.recipes.skyisland.archipelago.SkyIslandArchipelagoPlanner;
import io.github.nidaba.skyforge.recipes.skyisland.archipelago.SkyIslandArchipelagoRequest;
import io.github.nidaba.skyforge.recipes.skyisland.archipelago.SkyIslandGroupRole;
import io.github.nidaba.skyforge.recipes.skyisland.archipelago.SkyIslandGroupTemplate;
import io.github.nidaba.skyforge.recipes.skyisland.group.ProviderMorphologySpec;
import io.github.nidaba.skyforge.recipes.skyisland.group.SkyIslandGroupLayout;
import io.github.nidaba.skyforge.world.SkyIslandWorldCatalog;
import io.github.nidaba.skyforge.world.SkyIslandWorldCatalogCompiler;
import io.github.nidaba.skyforge.world.SkyIslandWorldVerticalReservation;
import java.util.List;

/** Deterministic two-island cluster specimen for the private-alpha terrain/ecology review. */
final class SkyforgeAlphaClusterCatalog {
    private static final String MASSIF_GROUP_ID = "sf-imp-1526-massif-anchor";
    private static final String BASIN_GROUP_ID = "sf-imp-1526-basin-satellite";
    private static final double MEMBER_RADIUS = 160.0;
    private static final double MEMBER_GAP = 72.0;

    private SkyforgeAlphaClusterCatalog() {}

    static SkyIslandWorldCatalog compile(long worldSeed) {
        return compile(worldSeed, false);
    }

    static SkyIslandWorldCatalog expanded(long worldSeed) {
        if (SkyforgeClusterSummits.hub()) return regionalPairEnabled() ? regionalPair(worldSeed) : naturalCluster(worldSeed);
        if (SkyforgeClusterSummits.enabled()) return summitComparison(worldSeed);
        return compile(worldSeed, true);
    }

    record Region(long seed, int x, int z) {}

    // The fixture seed controls a bounded eastern sector. Keep its envelope
    // well clear of spawn while allowing independent layout and geometry.
    static Region easternRegion(long seed) {
        var random = new java.util.SplittableRandom(seed ^ 0x53465f45415354L);
        return new Region(random.nextLong(), 16 * random.nextInt(192, 321), 16 * random.nextInt(-96, 97));
    }

    static boolean regionalPairEnabled() {
        return SkyforgeClusterSummits.hub() && Boolean.getBoolean("skyforge.dev.regionalPair");
    }

    static SkyIslandWorldCatalog regionalPair(long seed) {
        return regionalPair(seed, seed);
    }

    static SkyIslandWorldCatalog regionalPair(long seed, long easternSeed) {
        var west = naturalCluster(seed);
        var region = easternRegion(easternSeed);
        var east = naturalCluster(region.seed(), region.x(), region.z());
        var volumes = new java.util.ArrayList<>(west.volumes());
        // Reuse the three mixed profiles and provider windows with a new plan.
        for (var volume : east.volumes().subList(2, 5)) {
            var id = volume.id();
            var unique = new io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId(seed,
                    "sf-imp-1526-east-" + id.groupOrdinal(), volumes.size(), id.memberOrdinal(), id.geometrySeed());
            volumes.add(new io.github.nidaba.skyforge.world.SkyIslandWorldVolume(
                    unique, volume.bounds(), volume.compiledVolume()));
        }
        return new SkyIslandWorldCatalog(seed, volumes);
    }

    static SkyIslandWorldCatalog naturalCluster(long seed) {
        return naturalCluster(seed, 0, 0);
    }

    private static SkyIslandWorldCatalog naturalCluster(long seed, int centerX, int centerZ) {
        var groups = new java.util.ArrayList<SkyIslandGroupTemplate>();
        for (int i = 0; i < 5; i++) {
            int radius = SkyforgeClusterSummits.hubRadius(i);
            var member = new SkyIslandVolumeDescriptor(SkyIslandVolumeDescriptor.SCHEMA_VERSION_1,
                    seed, 0, 0, 224, radius, 42, SkyforgeClusterSummits.DEPTH, Math.round(radius * 0.28),
                    Math.PI / 6, 0.65, 0.60, 0.25, 0, 20);
            double reserve = Math.ceil(radius * 1.67);
            groups.add(new SkyIslandGroupTemplate("sf-imp-1526-hub-" + i,
                    i == 0 ? SkyIslandGroupRole.ANCHOR : SkyIslandGroupRole.SATELLITE,
                    member, reserve, MEMBER_GAP, 0,
                    List.of(ProviderMorphologySpec.full(SkyIslandMorphologyProviders.builtInId(hubFamily(i)))),
                    new SkyIslandGroupLayout.Cluster(392, 0, 0, 0), reserve));
        }
        var request = new SkyIslandArchipelagoRequest(seed, centerX, centerZ, 224, MEMBER_GAP, groups,
                new SkyIslandArchipelagoLayout.Hub(210, 0.35, 0.10, 0.35, centerX == 0 ? 68 : 36));
        return new SkyIslandWorldCatalogCompiler().compile(new SkyIslandArchipelagoPlanner().plan(request),
                SkyIslandMorphologyProviders.builtInRegistry(), new SkyIslandWorldVerticalReservation(144, 232));
    }

    static MorphologyFamily hubFamily(int ordinal) {
        return switch (ordinal) {
            case 0 -> MorphologyFamily.TABLELAND;
            case 1 -> MorphologyFamily.BASIN;
            case 2 -> MorphologyFamily.LOBED;
            case 3 -> MorphologyFamily.SPINE;
            case 4 -> MorphologyFamily.MASSIF;
            default -> throw new IllegalArgumentException("Unknown cluster island " + ordinal);
        };
    }

    static SkyIslandWorldCatalog summitComparison(long seed) {
        int spacing = SkyforgeClusterSummits.SPACING;
        var groups = new java.util.ArrayList<SkyIslandGroupTemplate>();
        for (int i = 0; i < 5; i++) {
            int radius = SkyforgeClusterSummits.radius(i);
            var member = new SkyIslandVolumeDescriptor(SkyIslandVolumeDescriptor.SCHEMA_VERSION_1,
                    seed, 0, 0, 224, radius, 42, SkyforgeClusterSummits.DEPTH, Math.round(radius * 0.28),
                    Math.PI / 6, 0.65, 0.60, 0.25, 0, 20);
            double reserve = Math.ceil(radius * 1.65);
            groups.add(new SkyIslandGroupTemplate("sf-imp-1526-scale-" + i,
                    i == 0 ? SkyIslandGroupRole.ANCHOR : SkyIslandGroupRole.SATELLITE,
                    member, reserve, MEMBER_GAP, 0,
                    List.of(ProviderMorphologySpec.full(SkyIslandMorphologyProviders.builtInId(MorphologyFamily.MASSIF))),
                    new SkyIslandGroupLayout.Cluster(spacing, 0, 0, 0), reserve));
        }
        var request = new SkyIslandArchipelagoRequest(seed, 2.0 * spacing, 0, 224, MEMBER_GAP, groups,
                new SkyIslandArchipelagoLayout.Arc(0, spacing, 0, 0, 0, 0, 0));
        return new SkyIslandWorldCatalogCompiler().compile(new SkyIslandArchipelagoPlanner().plan(request),
                SkyIslandMorphologyProviders.builtInRegistry(), new SkyIslandWorldVerticalReservation(144, 232));
    }

    private static SkyIslandWorldCatalog compile(long worldSeed, boolean expanded) {
        SkyIslandVolumeDescriptor member = new SkyIslandVolumeDescriptor(
                SkyIslandVolumeDescriptor.SCHEMA_VERSION_1,
                worldSeed,
                0.0,
                0.0,
                224.0,
                96.0,
                42.0,
                72.0,
                28.0,
                Math.PI / 6.0,
                0.65,
                0.60,
                0.25,
                0.0,
                20.0);
        SkyIslandGroupTemplate massif = new SkyIslandGroupTemplate(
                MASSIF_GROUP_ID,
                SkyIslandGroupRole.ANCHOR,
                member,
                MEMBER_RADIUS,
                MEMBER_GAP,
                0.0,
                List.of(
                        ProviderMorphologySpec.full(
                                SkyIslandMorphologyProviders.builtInId(MorphologyFamily.MASSIF))),
                new SkyIslandGroupLayout.Cluster(392.0, 0.0, 0.0, 0.0),
                MEMBER_RADIUS);
        SkyIslandGroupTemplate basin = new SkyIslandGroupTemplate(
                BASIN_GROUP_ID,
                SkyIslandGroupRole.SATELLITE,
                member,
                MEMBER_RADIUS,
                MEMBER_GAP,
                0.0,
                List.of(
                        ProviderMorphologySpec.full(
                                SkyIslandMorphologyProviders.builtInId(MorphologyFamily.BASIN))),
                new SkyIslandGroupLayout.Cluster(392.0, 0.0, 0.0, 0.0),
                MEMBER_RADIUS);
        var groups = new java.util.ArrayList<>(List.of(massif, basin));
        if (expanded) {
            for (var family : List.of(MorphologyFamily.TABLELAND, MorphologyFamily.SPINE, MorphologyFamily.LOBED)) {
                groups.add(new SkyIslandGroupTemplate("sf-imp-1526-" + family.name().toLowerCase(java.util.Locale.ROOT),
                        SkyIslandGroupRole.SATELLITE, member, MEMBER_RADIUS, MEMBER_GAP, 0.0,
                        List.of(ProviderMorphologySpec.full(SkyIslandMorphologyProviders.builtInId(family))),
                        new SkyIslandGroupLayout.Cluster(392.0, 0.0, 0.0, 0.0), MEMBER_RADIUS));
            }
        }
        var request = new SkyIslandArchipelagoRequest(
                worldSeed,
                (groups.size() - 1) * 196.0,
                0.0,
                224.0,
                MEMBER_GAP,
                groups,
                new SkyIslandArchipelagoLayout.Arc(0.0, 392.0, 0.0, 0.0, 0.0, 0.0, 52.0));
        var plan = new SkyIslandArchipelagoPlanner().plan(request);
        return new SkyIslandWorldCatalogCompiler().compile(
                plan,
                SkyIslandMorphologyProviders.builtInRegistry(),
                new SkyIslandWorldVerticalReservation(144.0, 112.0));
    }
}
