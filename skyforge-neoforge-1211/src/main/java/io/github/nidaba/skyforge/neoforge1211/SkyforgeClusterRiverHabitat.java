package io.github.nidaba.skyforge.neoforge1211;

import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent.SpawnPlacementCheck;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Development fixture only. Keep the island biome, use river ecology inside retained water. */
@EventBusSubscriber(modid = SkyforgeNeoForge1211Mod.MOD_ID)
final class SkyforgeClusterRiverHabitat {
    static boolean eligible(ServerLevel level, BlockPos pos) {
        int depth = SkyforgeClusterSummits.WATER - pos.getY();
        return depth >= 1 && depth <= 13 && SkyforgeClusterSummits.enabled()
                && SkyforgeClusterLake.enabled(level) && level.getServer().isSameThread()
                && level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null
                && SkyforgeClusterLake.data(level).riverHabitat(pos)
                && level.getFluidState(pos).is(FluidTags.WATER)
                && level.getFluidState(pos.below()).is(FluidTags.WATER)
                && level.getBlockState(pos.above()).is(Blocks.WATER);
    }

    @SubscribeEvent
    static void candidates(LevelEvent.PotentialSpawns event) {
        if (event.getMobCategory() != MobCategory.WATER_AMBIENT
                || !(event.getLevel() instanceof ServerLevel level) || !eligible(level, event.getPos())) return;
        for (var entry : event.getSpawnerDataList()) if (entry.type == EntityType.SALMON) return;
        // Reuse the registry entry itself. NaturalSpawner checks identity on the next group attempt.
        var river = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.RIVER);
        for (var entry : river.value().getMobSettings().getMobs(MobCategory.WATER_AMBIENT).unwrap()) {
            if (entry.type == EntityType.SALMON) event.addSpawnerData(entry);
        }
    }

    @SubscribeEvent
    static void placement(SpawnPlacementCheck event) {
        if (event.getEntityType() == EntityType.SALMON && event.getSpawnType() == MobSpawnType.NATURAL
                && event.getResult() == SpawnPlacementCheck.Result.DEFAULT && !event.getDefaultResult()
                && event.getLevel() instanceof ServerLevel level && eligible(level, event.getPos()))
            event.setResult(SpawnPlacementCheck.Result.SUCCEED);
    }

    static void verify(ServerLevel level, Set<Long> mask, String label) {
        int cells = 0;
        BlockPos witness = null;
        for (long key : mask) {
            var pos = BlockPos.of(key);
            if (!eligible(level, pos)) continue;
            cells++;
            if (witness == null || key < witness.asLong()) witness = pos;
        }
        if (witness != null) {
            var original = level.getBiome(witness).value().getMobSettings().getMobs(MobCategory.WATER_AMBIENT);
            var candidates = EventHooks.getPotentialSpawns(level, MobCategory.WATER_AMBIENT, witness, original);
            if (candidates.unwrap().stream().noneMatch(entry -> entry.type == EntityType.SALMON)
                    || !SpawnPlacements.isSpawnPositionOk(EntityType.SALMON, level, witness)
                    || !SpawnPlacements.checkSpawnRules(EntityType.SALMON, level, MobSpawnType.NATURAL,
                            witness, RandomSource.create(0)) || eligible(level, witness.above(16)))
                throw new IllegalStateException("River habitat check failed at " + witness);
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(label + "FishCells", cells,
                label + "FishWitness", witness == null ? "none" : witness.toShortString()));
    }
}
