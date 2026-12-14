package io.github.nidaba.skyforge.neoforge1211;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.saveddata.SavedData;

/** Static, non-excavating retained-water experiment for the reviewed Basin only. */
final class SkyforgeClusterLake extends SavedData {
    static final int Y = 260;
    private static final String NAME = "skyforge_cluster_lake_v1";
    private static final Factory<SkyforgeClusterLake> FACTORY =
            new Factory<>(SkyforgeClusterLake::new, SkyforgeClusterLake::load);
    private Set<Long> cells = Set.of();
    private final SkyforgeClusterCave cave = new SkyforgeClusterCave();

    SkyforgeClusterCave cave() {
        return cave;
    }
    private int fenced;

    static boolean enabled(ServerLevel level) {
        return Boolean.getBoolean(SkyforgeNeoForge1211DevRuntime.ALPHA_CLUSTER_REVIEW_PROPERTY)
                && level.dimension().equals(Level.OVERWORLD) && level.getSeed() == 592850352L
                && level.getChunkSource().getGenerator() instanceof SkyforgeNoiseBasedChunkGenerator;
    }

    static SkyforgeClusterLake data(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    static boolean fence(ServerLevel level, BlockPos pos) {
        if (!enabled(level) || pos.getY() > Y) return false;
        var lake = data(level);
        if (!lake.contains(pos) && !lake.cave.water(pos)) return false;
        lake.fenced++;
        return true;
    }

    void verifyFallingTick(ServerLevel level, BlockPos p) {
        var state = level.getFluidState(p);
        int before = fenced;
        if (state.getType() != Fluids.FLOWING_WATER || !state.getValue(net.minecraft.world.level.material.FlowingFluid.FALLING)) {
            throw new IllegalStateException("Missing falling water at " + p);
        }
        Fluids.FLOWING_WATER.tick(level, p, state);
        if (fenced <= before || !level.getFluidState(p).equals(state)) {
            throw new IllegalStateException("Cave spring tick fence failed");
        }
    }

    void verifyPoolTick(ServerLevel level, BlockPos anchor) {
        int before = fenced;
        Fluids.WATER.tick(level, anchor, level.getFluidState(anchor));
        if (fenced <= before || !level.getFluidState(anchor).isSource()) {
            throw new IllegalStateException("Basin pool tick fence failed");
        }
    }

    boolean placed() {
        return !cells.isEmpty();
    }

    boolean contains(BlockPos pos) {
        return cells.contains(pos.asLong());
    }

    private static SkyforgeClusterLake load(CompoundTag tag, HolderLookup.Provider registries) {
        var lake = new SkyforgeClusterLake();
        var positions = new HashSet<Long>();
        for (long key : tag.getLongArray("cells")) positions.add(key);
        if (positions.size() != 3410 || !positions.contains(BlockPos.asLong(389, Y, -34))) {
            throw new IllegalStateException("Invalid persisted Basin lake");
        }
        lake.cells = Set.copyOf(positions);
        lake.cave.restore(tag.getLongArray("dryCave"));
        lake.cave.restoreExtension(tag.getLongArray("providerExtension"));
        lake.cave.restorePool(tag.getLongArray("cavePool"), lake);
        if (tag.contains("providerShift")) lake.cave.restoreShift(tag.getInt("providerShift"));
        lake.cave.entrance.loadShape(tag);
        lake.cave.restoreShallows(tag.getLongArray("shoreWater"));
        lake.cave.restoreCascade(tag.getLongArray("caveSpring"));
        return lake;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLongArray("cells", cells.stream().mapToLong(Long::longValue).sorted().toArray());
        tag.putLongArray("dryCave", cave.saved());
        tag.putLongArray("providerExtension", cave.savedExtension());
        var pool = cave.savedPool();
        if (pool.length > 0) tag.putLongArray("cavePool", pool);
        var shore = cave.savedShallows();
        if (shore.length > 0) tag.putLongArray("shoreWater", shore);
        var spring = cave.savedCascade();
        if (spring.length > 0) tag.putLongArray("caveSpring", spring);
        if (cave.providerShift() != null) tag.putInt("providerShift", cave.providerShift());
        tag.putLongArray("westEntrance", cave.entrance.saved());
        cave.entrance.saveShape(tag);
        return tag;
    }

    boolean install(ServerLevel level, List<SkyforgeClusterWaterSurvey.Fill> pool) {
        if (!enabled(level) || placed() || pool.size() != 847) return false;
        var mask = new HashSet<Long>();
        for (var column : pool) {
            if (column.floor() < Y - 8 || column.floor() >= Y) return false;
            for (int y = column.floor() + 1; y <= Y; y++) {
                var pos = new BlockPos(column.x(), y, column.z());
                if (!level.getBlockState(pos).isAir()) return false;
                mask.add(pos.asLong());
            }
        }
        if (mask.size() != 3410 || !mask.contains(BlockPos.asLong(389, Y, -34))) return false;
        cells = Set.copyOf(mask);
        try {
            for (long key : cells) {
                var pos = BlockPos.of(key);
                if (!level.setBlock(pos, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)) {
                    throw new IllegalStateException("Basin lake write failed at " + pos);
                }
            }
            setDirty();
            return true;
        } catch (RuntimeException failure) {
            for (long key : cells) {
                var pos = BlockPos.of(key);
                if (level.getBlockState(pos).is(Blocks.WATER)) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
            cells = Set.of();
            throw failure;
        }
    }

    void verify(ServerLevel level) {
        if (!placed()) throw new IllegalStateException("Missing Basin lake");
        int before = fenced;
        long digest = 0xcbf29ce484222325L;
        int surface = 0;
        for (long key : cells.stream().mapToLong(Long::longValue).sorted().toArray()) {
            var pos = BlockPos.of(key);
            var state = level.getBlockState(pos);
            if (!state.is(Blocks.WATER) || !state.getFluidState().isSource()) {
                throw new IllegalStateException("Lost lake source at " + pos);
            }
            if (pos.getY() == Y) surface++;
            digest = (digest ^ key) * 0x100000001b3L;
            for (Direction direction : Direction.values()) {
                var neighbor = pos.relative(direction);
                if (contains(neighbor)) continue;
                var boundary = level.getBlockState(neighbor);
                if (!boundary.getFluidState().isEmpty()
                        || (direction != Direction.UP && !boundary.isCollisionShapeFullBlock(level, neighbor))) {
                    throw new IllegalStateException("Lake boundary changed at " + neighbor);
                }
            }
        }
        // Exercise the real fluid mixin even if the harness ticket does not tick fluids.
        var anchor = new BlockPos(389, Y, -34);
        Fluids.WATER.tick(level, anchor, level.getFluidState(anchor));
        if (fenced <= before || surface != 847) throw new IllegalStateException("Basin lake tick fence failed");
        cave.verify(level, this);
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("lakeCells", cells.size(),
                "lakeSurface", surface, "lakeDigest", Long.toUnsignedString(digest), "lakeTickFenced", true));
    }
}
