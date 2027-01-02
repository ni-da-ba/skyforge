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

/** Static, non-excavating retained water for the development cluster. */
final class SkyforgeClusterLake extends SavedData {
    static final int Y = 260;
    private static final String NAME = "skyforge_cluster_lake_v1";
    private static final Factory<SkyforgeClusterLake> FACTORY =
            new Factory<>(SkyforgeClusterLake::new, SkyforgeClusterLake::load);
    private Set<Long> cells = Set.of();
    private Set<Long> forest = Set.of();
    private final Map<String, Set<Long>> members = new java.util.HashMap<>();
    private final Set<Long> memberWater = new HashSet<>();
    // Invalidate staged membership checks before any live change to contains().
    // Loading a save constructs a separate instance with its own identity.
    private Object waterStamp = new Object();
    Object waterStamp() { return waterStamp; }
    // Fresh acceptance only. Never used to generate or restore blocks.
    private final Map<BlockPos, net.minecraft.world.level.block.Block> spawnBed = new java.util.HashMap<>();
    private final Set<Long> protectedBanks = new HashSet<>();

    boolean protectsBank(BlockPos p) {
        return protectedBanks.contains(p.asLong());
    }

    private void retainBanks(Set<Long> mask) {
        for (var p : SkyforgeClusterLakeBed.faces(mask).keySet()) protectedBanks.add(p.asLong());
    }
    private final Map<Long, Long> riverSurfaces = new java.util.HashMap<>();
    private final Map<Integer, SkyforgeClusterClimate> climates = new java.util.HashMap<>();

    // Build once per resolved member from retained provider river columns.
    // Rebuild from the saved water mask on reopen. Stacked islands do not share a mask.
    SkyforgeClusterClimate climate(ServerLevel level, int ordinal) {
        var mask = members.get("member" + ordinal);
        if (mask == null) throw new IllegalStateException("Climate before river selection " + ordinal);
        return climates.computeIfAbsent(ordinal, ignored -> {
            var wet = new HashSet<Long>();
            for (long key : riverSurfaces.values()) if (mask.contains(key)) {
                var p = BlockPos.of(key);
                wet.add(BlockPos.asLong(p.getX() >> 2, 0, p.getZ() >> 2));
            }
            return new SkyforgeClusterClimate(level, ordinal, wet);
        });
    }

    boolean riverHabitat(BlockPos p) {
        Long surface = riverSurfaces.get(BlockPos.asLong(p.getX(), 0, p.getZ()));
        if (surface == null) return false;
        int depth = BlockPos.of(surface).getY() - p.getY();
        return depth >= 1 && depth <= 13
                && memberWater.contains(p.asLong()) && memberWater.contains(p.above().asLong())
                && memberWater.contains(p.below().asLong());
    }
    private SkyforgeSpineCascade cascade;

    private void registerCascade(SkyforgeSpineCascade value) {
        waterStamp = new Object();
        cascade = value;
        value.water().keySet().forEach(p -> memberWater.add(p.asLong()));
    }
    private final Map<String, SkyforgeClusterStream> feeders = new java.util.HashMap<>();

    private final SkyforgeClusterHubCaves hubCaves = new SkyforgeClusterHubCaves();
    void traceAquifer(String label, SkyforgeClusterAquiferForecast forecast) {
        hubCaves.traceAquifer(label, forecast);
    }

    void compareAquifer(String label, SkyforgeClusterAquiferForecast prediction) {
        hubCaves.compareAquifer(label, prediction);
    }

    boolean protectsPassage(BlockPos p) { return hubCaves.protects(p); }

    boolean passageAir(String label, BlockPos p) { return hubCaves.air(label, p); }

    boolean passageReady(ServerLevel level, String label, Set<Long> keys) {
        return hubCaves.ready(level, this, label, keys);
    }

    boolean resolved(String label) { return members.containsKey(label); }

    boolean finishInteriors(ServerLevel level, int ordinal, Set<Long> keys) {
        return hubCaves.finish(level, "member" + ordinal, keys, ordinal);
    }

    void installMember(ServerLevel level, io.github.nidaba.skyforge.world.SkyIslandWorldVolume volume,
            String label, SkyforgeClusterWaterSurvey.Choice choice, SkyforgeClusterWaterSurvey survey,
            SkyforgeClusterWaterSurvey.Terrain terrain, net.minecraft.resources.ResourceKey<net.minecraft.world.level.biome.Biome> land,
            SkyforgeClusterWaterPlan.Prepared geometry) {
        if (resolved(label) || !enabled(level)) return;
        long phase = System.nanoTime();
        boolean landscape = SkyforgeClusterLandscape.transfers(volume.id());
        if (geometry != null && !geometry.choice().equals(choice))
            throw new IllegalStateException("Stale water geometry " + label);
        Set<Long> mask = geometry == null ? new HashSet<>() : geometry.mask();
        int checked = 0;
        if (choice != null) {
            var exclusive = new java.util.HashMap<Long, Boolean>();
            for (var column : choice.columns()) {
                // A single candidate across the entire loaded chunk rules out
                // another owner only inside its vertical span.
                int cx = column.x() >> 4, cz = column.z() >> 4;
                boolean sole = landscape && exclusive.computeIfAbsent(
                        net.minecraft.world.level.ChunkPos.asLong(cx, cz), ignored -> {
                            var chunk = level.getChunkSource().getChunkNow(cx, cz);
                            if (chunk == null) return false;
                            var candidates = SkyforgeNeoForge1211SurfaceStage.activeAdapter().candidateVolumes(chunk);
                            return candidates.size() == 1 && candidates.getFirst().id().equals(volume.id());
                        });
                for (int y = column.floor() + 1; y <= choice.y(); y++) {
                    var p = new BlockPos(column.x(), y, column.z());
                    if (!volume.bounds().contains(p.getX(), y, p.getZ()) || contains(p)
                            || !level.isEmptyBlock(p) || ((!sole || level.isOutsideBuildHeight(p))
                            && SkyforgeNeoForge1211SurfaceStage.isSolidOwnedByOtherVolume(
                                    volume.id(), p.getX(), y, p.getZ()).orElse(true))) {
                        members.put(label, Set.of());
                        setDirty();
                        return;
                    }
                    if (geometry == null) mask.add(p.asLong());
                    else if (!mask.contains(p.asLong())) throw new IllegalStateException("Missing water cell " + p);
                    checked++;
                }
            }
        }
        if (geometry != null && checked != mask.size()) throw new IllegalStateException("Water mask mismatch " + label);
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(label + "WaterCheck", phase);
        phase = System.nanoTime();
        waterStamp = new Object();
        memberWater.addAll(mask);
        try {
            for (long key : mask) {
                if (!level.setBlock(BlockPos.of(key), Blocks.WATER.defaultBlockState(), flags)) {
                    throw new IllegalStateException("Failed " + label + " lake");
                }
            }
            SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(label + "WaterFill", phase);
            phase = System.nanoTime();
            if (SkyforgeClusterSummits.enabled() && choice != null) {
                for (var column : choice.columns()) {
                    if (survey.river(column.x(), column.z()))
                        riverSurfaces.put(BlockPos.asLong(column.x(), 0, column.z()),
                                BlockPos.asLong(column.x(), choice.y(), column.z()));
                }
                if (SkyforgeClusterSummits.hub()) SkyforgeClusterBiomeField.rivers(level, volume.id(), mask, riverSurfaces);
            }
            SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(label + "WaterBiome", phase);
            phase = System.nanoTime();
            // Geometry is fixed for this installation. Never cache live states,
            // and recompute faces independently for the later save/reopen audit.
            var faces = geometry == null ? SkyforgeClusterLakeBed.faces(mask) : geometry.faces();
            if (!mask.isEmpty()) SkyforgeClusterLakeBed.finish(level, mask, choice.y(), survey, label, landscape, land, faces);
            SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(label + "WaterBed", phase);
            phase = System.nanoTime();
            members.put(label, geometry == null ? Set.copyOf(mask) : mask);
            if (SkyforgeClusterSummits.hub()) {
                for (var p : faces.keySet()) protectedBanks.add(p.asLong());
                if (choice != null && SkyforgeAutomatedAcceptanceHarness.serverMode())
                    SkyforgeClusterLakeBed.verifyFaces(level, faces, choice.y(), label + "BeforePlants");
                if (label.equals("member0") && SkyforgeAutomatedAcceptanceHarness.serverMode())
                    for (var p : faces.keySet()) spawnBed.put(p.immutable(), level.getBlockState(p).getBlock());
            }
            SkyforgeNeoForge1211BiomePopulationDevRuntime.regionalStep(label + "WaterBanks", phase);
            if (SkyforgeClusterSummits.hub()) hubCaves.begin(label, volume, land);
            setDirty();
        } catch (RuntimeException failure) {
            waterStamp = new Object();
            memberWater.removeAll(mask);
            riverSurfaces.values().removeIf(mask::contains);
            for (long key : mask) {
                var p = BlockPos.of(key);
                if (level.getBlockState(p).is(Blocks.WATER)) level.setBlock(p, Blocks.AIR.defaultBlockState(), flags);
            }
            throw failure;
        }
        if (mask.isEmpty() || landscape) return;
        // Resolve against the same owner-scoped ground as the lake, before decoration.
        var stream = new SkyforgeClusterStream();
        waterStamp = new Object();
        feeders.put(label, stream);
        stream.place(level, survey.channel(choice, terrain), choice.y(), terrain, this, survey, label);
        setDirty();
    }

    void verifyMember(ServerLevel level, String label, net.minecraft.resources.ResourceKey<net.minecraft.world.level.biome.Biome> land) {
        if (label.equals("member0") && !spawnBed.isEmpty()) {
            for (var entry : spawnBed.entrySet()) {
                var p = entry.getKey();
                var actual = level.getBlockState(p);
                if (!actual.is(entry.getValue()))
                    throw new IllegalStateException("Starting bed changed at " + p + " from " + entry.getValue()
                            + " to " + actual + " beneath " + level.getBlockState(p.above()));
            }
            spawnBed.clear();
        }
        if (SkyforgeClusterSummits.hub()) hubCaves.verify(level, this, label);
        if (label.equals("member3") && cascade != null) cascade.verify(level, this);
        var stream = feeders.get(label);
        var mask = java.util.Objects.requireNonNull(members.get(label), label);
        if (SkyforgeClusterSummits.hub() && SkyforgeAutomatedAcceptanceHarness.serverMode())
            hubCaves.auditField(level, label, mask, land);
        long digest = 0xcbf29ce484222325L;
        BlockPos anchor = null;
        for (long key : mask.stream().mapToLong(Long::longValue).sorted().toArray()) {
            var p = BlockPos.of(key);
            if (!level.getFluidState(p).isSource() || !level.getFluidState(p).is(Fluids.WATER)) {
                throw new IllegalStateException("Lost " + label + " water at " + p);
            }
            for (var d : Direction.values()) {
                var q = p.relative(d);
                if (mask.contains(q.asLong()) || (stream != null && stream.has(q))) continue;
                var state = level.getBlockState(q);
                if (!state.getFluidState().isEmpty() || (d != Direction.UP && !state.isCollisionShapeFullBlock(level, q))) {
                    throw new IllegalStateException("Open " + label + " at " + q);
                }
            }
            if (anchor == null || p.getY() > anchor.getY()) anchor = p;
            digest = (digest ^ key) * 0x100000001b3L;
        }
        if (anchor != null) {
            verifyPoolTick(level, anchor);
            if (stream != null && stream.size() > 0) stream.verify(level, this, mask, anchor.getY(), label);
            SkyforgeClusterLakeBed.verify(level, mask, anchor.getY(), label + "Bed");
            if (SkyforgeClusterSummits.enabled() && SkyforgeAutomatedAcceptanceHarness.serverMode())
                SkyforgeClusterRiverHabitat.verify(level, mask, label);
        }
        SkyforgeAutomatedAcceptanceHarness.record(Map.of(label + "StreamCells", stream == null ? 0 : stream.size(),
                label + "Water", mask.size(),
                label + "Anchor", anchor == null ? "dry" : anchor.toShortString(),
                label + "WaterDigest", Long.toUnsignedString(digest)));
    }
    private final SkyforgeClusterStream west = new SkyforgeClusterStream();
    private final SkyforgeClusterStream east = new SkyforgeClusterStream();
    // Transient search results only. Never retain live chunks between ticks.
    SkyforgeClusterWaterSurvey.Search westSearch;
    SkyforgeClusterWaterSurvey.Search eastSearch;
    long searchTick = Long.MIN_VALUE;

    boolean hasForest() {
        return !forest.isEmpty();
    }

    void feed(ServerLevel level, boolean western, SkyforgeClusterWaterSurvey.Choice choice,
            SkyforgeClusterWaterSurvey survey, SkyforgeClusterWaterSurvey.Terrain terrain) {
        var stream = western ? west : east;
        waterStamp = new Object();
        SkyforgeRuntimePerformanceMetrics.measure("cluster.stream", () -> {
            stream.place(level, survey.channel(choice, terrain), choice.y(), terrain, this, survey,
                    western ? "forest" : "shrubland");
            return stream.size();
        });
        setDirty();
    }
    private int forestY;
    private boolean forestResolved;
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
        if (!enabled(level)) return false;
        SkyforgeNeoForge1211BiomePopulationDevRuntime.observeWaterTick(level);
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
        return cells.contains(pos.asLong()) || forest.contains(pos.asLong()) || west.has(pos) || east.has(pos)
                || memberWater.contains(pos.asLong()) || memberStream(pos);
    }

    private boolean memberStream(BlockPos pos) {
        for (var stream : feeders.values()) if (stream.has(pos)) return true;
        return false;
    }

    boolean forestResolved() {
        return forestResolved;
    }

    // The cave needs a fixed water plane. The connected basin's
    // area and volume follow the terrain, within the survey's admission limits.
    static boolean validBasin(Set<Long> mask) {
        if (mask.size() > 4096) return false;
        int area = 0;
        for (long key : mask) {
            var p = BlockPos.of(key);
            if ((p.getX() >> 4) < 23 || (p.getX() >> 4) > 28 || (p.getZ() >> 4) < -4
                    || (p.getZ() >> 4) > 2 || p.getY() > Y || p.getY() <= Y - 8) return false;
            if (p.getY() == Y) area++;
            else if (!mask.contains(p.above().asLong())) return false;
        }
        if (area < 16) return false;
        var queue = new java.util.ArrayDeque<BlockPos>();
        var seen = new HashSet<Long>();
        queue.add(surfaceAnchor(mask));
        while (!queue.isEmpty()) {
            var p = queue.remove();
            if (!mask.contains(p.asLong()) || !seen.add(p.asLong())) continue;
            queue.add(p.north());
            queue.add(p.south());
            queue.add(p.west());
            queue.add(p.east());
        }
        return seen.size() == area;
    }

    private static BlockPos surfaceAnchor(Set<Long> mask) {
        return BlockPos.of(mask.stream().mapToLong(Long::longValue)
                .filter(key -> BlockPos.of(key).getY() == Y).min().orElseThrow());
    }

    private static SkyforgeClusterLake load(CompoundTag tag, HolderLookup.Provider registries) {
        var lake = new SkyforgeClusterLake();
        var positions = new HashSet<Long>();
        for (long key : tag.getLongArray("cells")) positions.add(key);
        if (!positions.isEmpty() && !validBasin(positions)) {
            throw new IllegalStateException("Invalid persisted Basin lake");
        }
        lake.cells = Set.copyOf(positions);
        // A legacy Basin save must never be retrofitted with a second lake.
        lake.forestResolved = !tag.contains("forestResolved") || tag.getBoolean("forestResolved");
        lake.forestY = tag.getInt("forestY");
        var forest = new HashSet<Long>();
        for (long key : tag.getLongArray("forestWater")) {
            var p = BlockPos.of(key);
            if (!forest.add(key) || forest.size() > 4096 || !inForestWindow(p.getX() >> 4, p.getZ() >> 4)
                    || p.getY() > lake.forestY || p.getY() <= lake.forestY - 8) {
                throw new IllegalStateException("Invalid stored Forest water");
            }
        }
        lake.forest = Set.copyOf(forest);
        for (var volume : SkyforgeNeoForge1211DevRuntime.catalog().volumes()) {
            if (volume.id().groupOrdinal() < 2 && !SkyforgeClusterLandscape.expanded()) continue;
            String label = "member" + volume.id().groupOrdinal();
            if (!tag.contains(label)) continue;
            var mask = new HashSet<Long>();
            for (long key : tag.getLongArray(label)) {
                var p = BlockPos.of(key);
                int limit = SkyforgeClusterLandscape.transfers(volume.id()) ? SkyforgeClusterLandscape.LIMIT : 4096;
                if (!volume.bounds().contains(p.getX(), p.getY(), p.getZ()) || !mask.add(key) || mask.size() > limit) {
                    throw new IllegalStateException("Invalid saved " + label + " lake");
                }
            }
            lake.members.put(label, Set.copyOf(mask));
            if (SkyforgeClusterSummits.hub()) lake.retainBanks(mask);
            lake.memberWater.addAll(mask);
            lake.hubCaves.restore(tag, label, volume, mask);
            if (tag.contains(label + "Stream")) {
                var descriptor = volume.compiledVolume().descriptor();
                int cx = (int) Math.floor(descriptor.centerX()) >> 4;
                int cz = (int) Math.floor(descriptor.centerZ()) >> 4;
                int y = mask.stream().mapToInt(key -> BlockPos.of(key).getY()).max().orElseThrow();
                var stream = new SkyforgeClusterStream();
                java.util.function.Predicate<BlockPos> admitted = p ->
                        Math.abs((p.getX() >> 4) - cx) <= 4 && Math.abs((p.getZ() >> 4) - cz) <= 4
                                && !lake.contains(p);
                var keys = tag.getLongArray(label + "Stream");
                if (label.equals("member3")) stream.loadSpine(keys, y, admitted);
                else stream.load(keys, y, admitted);
                stream.loadValley(tag.getLongArray(label + "Valley"));
                lake.feeders.put(label, stream);
            }
        }
        for (long key : tag.getLongArray("riverSurfaces")) {
            var p = BlockPos.of(key);
            if (!lake.memberWater.contains(key) || lake.memberWater.contains(p.above().asLong())
                    || lake.riverSurfaces.putIfAbsent(BlockPos.asLong(p.getX(), 0, p.getZ()), key) != null)
                throw new IllegalStateException("Invalid island river surface");
        }
        if (tag.contains("spineCascadeLip")) {
            if (!Set.of().equals(lake.members.get("member3")) || lake.feeders.containsKey("member3"))
                throw new IllegalStateException("Conflicting Spine water");
            lake.registerCascade(new SkyforgeSpineCascade(BlockPos.of(tag.getLong("spineCascadeLip"))));
        }
        lake.west.load(tag.getLongArray("westStream"), true, lake.forestY);
        lake.east.load(tag.getLongArray("eastStream"), false, Y);
        lake.east.loadValley(tag.getLongArray("eastValley"));
        lake.west.loadValley(tag.getLongArray("westValley"));
        if (positions.isEmpty()) return lake;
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
        hubCaves.save(tag);
        if (!riverSurfaces.isEmpty())
            tag.putLongArray("riverSurfaces", riverSurfaces.values().stream().mapToLong(Long::longValue).sorted().toArray());
        if (cascade != null) tag.putLong("spineCascadeLip", cascade.lip().asLong());
        members.forEach((label, mask) -> tag.putLongArray(label, mask.stream().mapToLong(Long::longValue).sorted().toArray()));
        tag.putLongArray("westStream", west.save());
        feeders.forEach((label, stream) -> {
            tag.putLongArray(label + "Stream", stream.save());
            tag.putLongArray(label + "Valley", stream.valleyKeys());
        });
        tag.putLongArray("eastStream", east.save());
        tag.putLongArray("eastValley", east.valleyKeys());
        tag.putLongArray("westValley", west.valleyKeys());
        tag.putLongArray("forestWater", forest.stream().mapToLong(Long::longValue).sorted().toArray());
        tag.putInt("forestY", forestY);
        tag.putBoolean("forestResolved", forestResolved);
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

    static boolean inForestWindow(int x, int z) {
        return x >= -7 && x <= -2 && z >= -4 && z <= 2;
    }

    void installForest(ServerLevel level, SkyforgeClusterWaterSurvey.Choice choice, SkyforgeClusterWaterSurvey survey) {
        if (forestResolved || !enabled(level)) return;
        forestResolved = true;
        setDirty();
        if (choice == null) return;
        var mask = new HashSet<Long>();
        for (var c : choice.columns()) {
            if (!inForestWindow(c.x() >> 4, c.z() >> 4) || c.floor() < choice.y() - 8) return;
            for (int y = c.floor() + 1; y <= choice.y(); y++) {
                var p = new BlockPos(c.x(), y, c.z());
                if (!level.getBlockState(p).isAir() || contains(p) || !mask.add(p.asLong())) return;
            }
        }
        forestY = choice.y();
        waterStamp = new Object();
        forest = Set.copyOf(mask);
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        try {
            for (long key : forest) {
                if (!level.setBlock(BlockPos.of(key), Blocks.WATER.defaultBlockState(), flags)) {
                    throw new IllegalStateException("Forest pool write failed");
                }
            }
            SkyforgeClusterLakeBed.finish(level, forest, forestY, survey, "shoreForest");
            setDirty();
        } catch (RuntimeException failure) {
            for (long key : forest) {
                var p = BlockPos.of(key);
                if (level.getBlockState(p).is(Blocks.WATER)) level.setBlock(p, Blocks.AIR.defaultBlockState(), flags);
            }
            waterStamp = new Object();
            forest = Set.of();
            throw failure;
        }
    }

    boolean install(ServerLevel level, List<SkyforgeClusterWaterSurvey.Fill> pool, SkyforgeClusterWaterSurvey survey) {
        if (!enabled(level) || placed()) return false;
        var mask = new HashSet<Long>();
        for (var column : pool) {
            if (column.floor() < Y - 8 || column.floor() >= Y) return false;
            for (int y = column.floor() + 1; y <= Y; y++) {
                var pos = new BlockPos(column.x(), y, column.z());
                if (!level.getBlockState(pos).isAir()) return false;
                mask.add(pos.asLong());
            }
        }
        if (!validBasin(mask)) return false;
        waterStamp = new Object();
        cells = Set.copyOf(mask);
        try {
            for (long key : cells) {
                var pos = BlockPos.of(key);
                if (!level.setBlock(pos, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)) {
                    throw new IllegalStateException("Basin lake write failed at " + pos);
                }
            }
            SkyforgeClusterLakeBed.finish(level, cells, Y, survey, "shoreBasin");
            setDirty();
            return true;
        } catch (RuntimeException failure) {
            for (long key : cells) {
                var pos = BlockPos.of(key);
                if (level.getBlockState(pos).is(Blocks.WATER)) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
            waterStamp = new Object();
            cells = Set.of();
            throw failure;
        }
    }

    void verify(ServerLevel level) {
        if (SkyforgeClusterLandscape.expanded()) {
            verifyMember(level, "member0", net.minecraft.world.level.biome.Biomes.FOREST);
            verifyMember(level, "member1", SkyforgeNeoForge1211BiomePopulationDevRuntime.UPPER_BIOME);
            return;
        }
        verifyForest(level);
        if (!placed()) throw new IllegalStateException("Missing Basin lake");
        west.verify(level, this, forest, forestY, "forest");
        east.verify(level, this, cells, Y, "shrubland");
        SkyforgeClusterLakeBed.verify(level, cells, Y, "shoreBasin");
        SkyforgeClusterLakeBed.verify(level, forest, forestY, "shoreForest");
        int before = fenced;
        long digest = 0xcbf29ce484222325L;
        int surface = 0;
        for (long key : cells.stream().mapToLong(Long::longValue).sorted().toArray()) {
            var pos = BlockPos.of(key);
            var state = level.getBlockState(pos);
            if (!(state.is(Blocks.WATER) || state.is(Blocks.SEAGRASS) || state.is(Blocks.TALL_SEAGRASS))
                    || !state.getFluidState().isSource()) {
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
        var anchor = surfaceAnchor(cells);
        Fluids.WATER.tick(level, anchor, level.getFluidState(anchor));
        if (fenced <= before || !validBasin(cells)) throw new IllegalStateException("Basin lake tick fence failed");
        cave.verify(level, this);
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("lakeCells", cells.size(),
                "lakeSurface", surface, "lakeDigest", Long.toUnsignedString(digest), "lakeTickFenced", true));
    }

    private void verifyForest(ServerLevel level) {
        long digest = 0xcbf29ce484222325L;
        int area = 0;
        BlockPos anchor = null;
        for (long key : forest.stream().mapToLong(Long::longValue).sorted().toArray()) {
            var p = BlockPos.of(key);
            var state = level.getBlockState(p);
            if (!(state.is(Blocks.WATER) || state.is(Blocks.SEAGRASS) || state.is(Blocks.TALL_SEAGRASS))
                    || !state.getFluidState().isSource()) {
                throw new IllegalStateException("Lost Forest source at " + p);
            }
            if (p.getY() == forestY) {
                if (anchor == null) anchor = p;
                area++;
            }
            digest = (digest ^ key) * 0x100000001b3L;
            for (var d : Direction.values()) {
                var q = p.relative(d);
                if (contains(q)) continue;
                var wall = level.getBlockState(q);
                if (!wall.getFluidState().isEmpty() || (d != Direction.UP && !wall.isCollisionShapeFullBlock(level, q))) {
                    throw new IllegalStateException("Forest pool boundary changed at " + q);
                }
            }
        }
        if (anchor == null) throw new IllegalStateException("No selected Forest water");
        int x = 0, z = 0;
        for (long key : forest) {
            var p = BlockPos.of(key);
            if (p.getY() == forestY) {
                x += p.getX();
                z += p.getZ();
            }
        }
        var center = new BlockPos(Math.floorDiv(x, area), forestY, Math.floorDiv(z, area));
        verifyPoolTick(level, anchor);
        SkyforgeAutomatedAcceptanceHarness.record(Map.of("forestLakeCells", forest.size(),
                "forestLakeCenter", center.toShortString(),
                "forestLakeSurface", area, "forestLakeAnchor", anchor.toShortString(),
                "forestLakeDigest", Long.toUnsignedString(digest)));
    }
}
