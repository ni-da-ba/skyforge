package io.github.nidaba.skyforge.neoforge1211;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.WeakHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.carver.CarvingContext;
import net.minecraft.world.level.levelgen.carver.ConfiguredWorldCarver;

/** Run source-biome carvers in provider coordinates after all surface evidence is captured.
 * Only the detached target is mutated. Never request remote chunks from the island world. */
final class SkyforgeClusterSourceCarvers {
    // Adjacent targets share 272 of 289 origins. Never cache the target-specific
    // carve, its random cursor, aquifer, mask or a reference to the region.
    private record Start(int index, ConfiguredWorldCarver<?> carver) {}
    private static final Map<RandomState, Origins> ORIGINS = new WeakHashMap<>();

    private static synchronized Origins origins(RandomState state, NoiseBasedChunkGenerator generator, long seed) {
        Origins current = ORIGINS.get(state);
        if (current == null || current.generator != generator || current.seed != seed) {
            current = new Origins(generator, seed);
            ORIGINS.put(state, current);
        }
        return current;
    }

    private static final class Origins {
        private final NoiseBasedChunkGenerator generator;
        private final long seed;
        private final LinkedHashMap<Long, List<Start>> entries = new LinkedHashMap<>(512, 0.75f, true);

        Origins(NoiseBasedChunkGenerator generator, long seed) {
            this.generator = generator;
            this.seed = seed;
        }

        List<Start> lookup(ChunkPos origin) {
            synchronized (entries) {
                return entries.get(origin.toLong());
            }
        }

        List<Start> resolve(ChunkPos origin, RandomState state, WorldgenRandom random) {
            // Sample outside the lock. Concurrent misses may do the same deterministic work.
            var settings = generator.getBiomeSource().getNoiseBiome(origin.x * 4, 0, origin.z * 4, state.sampler())
                    .value().getGenerationSettings();
            var selected = new ArrayList<Start>();
            int index = 0;
            for (var holder : settings.getCarvers(GenerationStep.Carving.AIR)) {
                random.setLargeFeatureSeed(seed + index, origin.x, origin.z);
                var carver = holder.value();
                if (carver.isStartChunk(random)) selected.add(new Start(index, carver));
                index++;
            }
            var result = List.copyOf(selected);
            synchronized (entries) {
                entries.put(origin.toLong(), result);
                if (entries.size() > 4096) entries.pollFirstEntry();
            }
            return result;
        }
    }

    static void capture(MinecraftNativeSurfaceSnapshot.SourceInputs inputs, NoiseBasedChunkGenerator generator, RandomState state,
            ProtoChunk chunk, SkyforgeClusterProviderCaveSurvey.Sample sample) {
        var noise = chunk.getOrCreateNoiseChunk(unused -> {
            throw new IllegalStateException("Missing detached provider noise");
        });
        var context = new CarvingContext(generator, inputs.registries(), chunk.getHeightAccessorForGeneration(),
                noise, state, generator.generatorSettings().value().surfaceRule());
        var mask = new CarvingMask(chunk.getHeight(), chunk.getMinBuildHeight());
        var source = generator.getBiomeSource();
        var sampler = state.sampler();
        var biomes = inputs.biomes().withDifferentSource((x, y, z) -> source.getNoiseBiome(x, y, z, sampler));
        var random = new WorldgenRandom(new LegacyRandomSource(0L));
        var target = chunk.getPos();
        long seed = inputs.seed();
        var origins = origins(state, generator, seed);
        int misses = 0;
        for (int dx = -8; dx <= 8; dx++) for (int dz = -8; dz <= 8; dz++) {
            var origin = new ChunkPos(target.x + dx, target.z + dz);
            var starts = origins.lookup(origin);
            if (starts == null) {
                starts = origins.resolve(origin, state, random);
                misses++;
            }
            for (var start : starts) {
                // Replay the successful predicate to consume its exact random draws.
                random.setLargeFeatureSeed(seed + start.index(), origin.x, origin.z);
                if (!start.carver().isStartChunk(random))
                    throw new IllegalStateException("Provider carver start changed for " + origin);
                start.carver().carve(context, chunk, biomes::getBiome, random, noise.aquifer(), origin, mask);
            }
        }
        SkyforgeRuntimePerformanceMetrics.recordSample("terrain.providerSnapshot.carverOriginMisses", misses);
        SkyforgeRuntimePerformanceMetrics.recordSample("terrain.providerSnapshot.carverOriginHits", 289 - misses);
        // A mask records attempts, including rejected cuts and wet aquifer cells.
        mask.stream(target).forEach(p -> {
            int i = SkyforgeClusterGeology.index(p.getX(), p.getY(), p.getZ(), 0, sample.bottom,
                    ((sample.rock.length() + 255) >> 8) * 256);
            if (i >= 0 && sample.rock.get(i) && chunk.getBlockState(p).isAir()) sample.carved.set(i);
        });
    }

    static boolean outsideSpawn(BlockPos p) {
        return Math.abs(p.getX()) > 12 || Math.abs(p.getZ()) > 12;
    }

    static void collect(SkyforgeClusterProviderCaveSurvey.Sample sample, ChunkPos target, int shift,
            java.util.function.Predicate<BlockPos> safe, Set<BlockPos> out) {
        for (int i = sample.carved.nextSetBit(0); i >= 0; i = sample.carved.nextSetBit(i + 1)) {
            var p = new BlockPos(target.getMinBlockX() + (i & 15), sample.bottom + (i >> 8) + shift,
                    target.getMinBlockZ() + ((i >> 4) & 15));
            if (safe.test(p)) out.add(p);
        }
    }

    // A short link matters even when it would fail the isolated-pocket minimum.
    static void integrate(Set<BlockPos> air, Set<BlockPos> cuts, String label) {
        cuts.removeAll(air);
        var remaining = new LinkedHashSet<>(cuts);
        boolean report = label != null && SkyforgeAutomatedAcceptanceHarness.serverMode();
        int before = report ? SkyforgeClusterHubCaves.systems(air) : 0;
        int crosses = 0, touches = 0, added = 0, isolated = 0;
        BlockPos witness = null;
        int largest = 0;
        while (!remaining.isEmpty()) {
            var part = SkyforgeClusterProviderPassage.take(remaining, Integer.MAX_VALUE);
            boolean connected = false, across = false;
            var first = part.iterator().next();
            for (var p : part) {
                if ((p.getX() >> 4) != (first.getX() >> 4) || (p.getZ() >> 4) != (first.getZ() >> 4)) across = true;
                for (var d : Direction.values()) if (air.contains(p.relative(d))) connected = true;
            }
            if (!connected && part.size() < 32) continue;
            if (connected) touches++;
            else isolated++;
            if (across) crosses++;
            if (part.size() > largest) {
                largest = part.size();
                witness = part.stream().filter(p -> part.contains(p.above()) && !part.contains(p.below())
                        && !air.contains(p.below())).findFirst().orElse(first);
            }
            added += part.size();
            air.addAll(part);
        }
        if (report)
            SkyforgeAutomatedAcceptanceHarness.record(Map.of(label + "CarverAdded", added,
                    label + "CarverJoins", before + isolated - SkyforgeClusterHubCaves.systems(air),
                    label + "CarverCrossings", crosses, label + "CarverContacts", touches,
                    label + "CarverLargest", largest, label + "CarverAt", witness == null ? "none" : witness.toShortString()));
    }
}
