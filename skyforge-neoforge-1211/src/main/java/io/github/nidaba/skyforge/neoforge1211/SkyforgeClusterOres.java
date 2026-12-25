package io.github.nidaba.skyforge.neoforge1211;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.feature.Feature;

/** Fresh hub rock only, after cave commit and before vegetation. */
final class SkyforgeClusterOres {
    private static final GenerationStep.Decoration STEP = GenerationStep.Decoration.UNDERGROUND_ORES;
    private static final java.util.regex.Pattern FEATURES = java.util.regex.Pattern.compile(
            "ore_(coal|iron|copper|gold|lapis|redstone|diamond|emerald|granite|andesite|diorite|tuff)(_.+)?");

    static boolean admits(String path) { return FEATURES.matcher(path).matches(); }

    static boolean active(SkyforgePopulationOperation operation) {
        return operation.generationStep() == STEP.ordinal() && SkyforgeClusterSummits.hub();
    }

    static void populate(ServerLevel level, SkyforgeNativeSurfacePopulationPlan plan, ChunkPos pos) {
        if (!SkyforgeClusterSummits.hub()) return;
        var ground = SkyforgeNeoForge1211SurfaceStage.clusterGround(pos).orElse(null);
        if (ground == null || ground.oresFinished || ground.geology == null || ground.geology.oreHosts().isEmpty()) return;
        var sample = SkyforgeNativeSurfacePopulationCoordinator.findSurface(level, plan.volumeId(), pos).orElse(null);
        if (sample == null) return;
        var key = plan.biomeResolver().resolve(plan.volumeId(), sample.x(), sample.firstFreeY(), sample.z());
        var biome = level.registryAccess().registryOrThrow(Registries.BIOME).getHolder(key).orElseThrow();
        var steps = biome.value().getGenerationSettings().features();
        if (steps.size() <= STEP.ordinal()) return;
        var origin = new BlockPos(pos.getMinBlockX(), level.getMinBuildHeight(), pos.getMinBlockZ());
        int index = 0;
        var scope = SkyforgeDeferredPopulationPostProcessingBridge.open(level);
        try {
            for (var placed : steps.get(STEP.ordinal())) {
                int ordinal = index++;
                if (placed.unwrapKey().isEmpty()) continue;
                var name = placed.unwrapKey().orElseThrow().location();
                if (!SkyforgeCreateUndergroundResourceAuthority.admits(name, STEP)
                        || !name.getNamespace().equals("minecraft")
                        || placed.value().feature().value().feature() != Feature.ORE
                        || !admits(name.getPath()))
                    continue;
                var op = SkyforgePopulationOperation.create(plan.volumeId(), pos, name, STEP.ordinal(), ordinal);
                SkyforgeNativePlacedFeatureRunner.place(level, level.getChunkSource().getGenerator(), placed,
                        biome, op, origin, 0);
            }
        } finally {
            scope.close();
            // OreFeature edits section palettes directly, including across chunk
            // boundaries. Mark the loaded feature margin for the next save.
            for (int x = pos.x - 2; x <= pos.x + 2; x++) {
                for (int z = pos.z - 2; z <= pos.z + 2; z++) {
                    var target = level.getChunkSource().getChunkNow(x, z);
                    if (target != null && SkyforgeNeoForge1211SurfaceStage.clusterGround(target.getPos()).isPresent())
                        target.setUnsaved(true);
                }
            }
        }
        ground.oresFinished = true;
    }
}
