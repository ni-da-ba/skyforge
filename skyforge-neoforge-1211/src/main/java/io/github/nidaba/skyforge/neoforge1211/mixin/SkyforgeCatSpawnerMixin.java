package io.github.nidaba.skyforge.neoforge1211.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.nidaba.skyforge.neoforge1211.SkyforgeNoiseBasedChunkGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.CatSpawner;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A FULL ticket can precede the actual chunk. Do not force generation for a spawn probe. */
@Mixin(CatSpawner.class)
abstract class SkyforgeCatSpawnerMixin {
    @WrapOperation(method = "tick", require = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/SpawnPlacements;isSpawnPositionOk(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)Z"))
    private boolean skyforge$readyForCat(EntityType<?> type, LevelReader reader, BlockPos pos,
            Operation<Boolean> original) {
        if (type == EntityType.CAT && reader instanceof ServerLevel level
                && level.dimension().equals(Level.OVERWORLD)
                && Boolean.getBoolean("skyforge.dev.alphaClusterReview")
                && level.getChunkSource().getGenerator() instanceof SkyforgeNoiseBasedChunkGenerator) {
            // The ground, feet and head checks all read the same column.
            boolean ready = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
            if (Boolean.getBoolean("skyforge.dev.acceptanceHarness"))
                System.out.println("Skyforge cat candidate ready=" + ready + " at " + pos);
            if (!ready) return false;
        }
        return original.call(type, reader, pos);
    }
}
