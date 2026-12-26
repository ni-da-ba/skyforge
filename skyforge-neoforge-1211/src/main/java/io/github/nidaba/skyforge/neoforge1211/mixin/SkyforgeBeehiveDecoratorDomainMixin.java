package io.github.nidaba.skyforge.neoforge1211.mixin;

import io.github.nidaba.skyforge.neoforge1211.SkyforgeWorldGenRegionDomainBridge;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.feature.treedecorators.BeehiveDecorator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The vanilla one-argument shuffle uses JVM-global randomness even during seeded tree placement. */
@Mixin(BeehiveDecorator.class)
abstract class SkyforgeBeehiveDecoratorDomainMixin {
    @Redirect(method = "place", at = @At(value = "INVOKE",
            target = "Ljava/util/Collections;shuffle(Ljava/util/List;)V", remap = false))
    private void skyforge$orderNestSites(List<BlockPos> sites) {
        SkyforgeWorldGenRegionDomainBridge.shuffleNestSites(sites);
    }
}
