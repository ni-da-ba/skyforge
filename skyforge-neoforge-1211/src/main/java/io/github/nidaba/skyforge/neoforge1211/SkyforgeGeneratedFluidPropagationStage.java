package io.github.nidaba.skyforge.neoforge1211;

import io.github.nidaba.skyforge.world.SkyIslandWorldVolumeId;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Persistent provenance and asynchronous exact-volume fence for fluids created by admitted native
 * {@code FLUID_SPRINGS} or {@code LAKES} population.
 *
 * <p>Synchronous spring feature execution remains governed by the existing population execution
 * scope. This stage records only fluid states/ticks produced while that explicitly admitted phase
 * is active. Later {@link net.minecraft.world.level.material.FlowingFluid} ticks recover the
 * originating exact Skyforge volume from per-level SavedData and temporarily reinstate a
 * propagation-only ownership scope.
 *
 * <p>Ordinary Minecraft fluids carry no provenance and are therefore untouched. Native Skyforge
 * spring fluids are additionally kept one compiled-owner voxel inside the exact-volume shell.
 * Admitted native lakes retain the historical exact-owner boundary. Carved cave AIR therefore
 * remains traversable for both, while only spring provenance treats the outer shell as impermeable
 * so a vanilla spring cannot become an accidental floating-island waterfall. Authored hydrology
 * will use an explicit outlet policy rather than the native-spring domain.
 */
public final class SkyforgeGeneratedFluidPropagationStage {
    // Only active during a single sealed aquifer source write in the development cluster.
    private static final ThreadLocal<InitialSource> INITIAL = new ThreadLocal<>();
    private record InitialSource(Object queue, BlockPos position, long due, int offset) {}

    static boolean placeSealedSource(ServerLevel level, BlockPos position, int flags, int offset,
            net.minecraft.world.level.chunk.LevelChunk host) {
        if (offset == 0) return writeSource(level, position, flags, host);
        if (INITIAL.get() != null) throw new IllegalStateException("Nested aquifer source");
        INITIAL.set(new InitialSource(level.getFluidTicks(), position,
                level.getGameTime() + Fluids.WATER.getTickDelay(level), offset));
        try {
            return writeSource(level, position, flags, host);
        } finally {
            INITIAL.remove();
        }
    }

    // Only for validated rock in the synchronous development aquifer commit.
    // LevelChunk runs light, heightmap and onPlace hooks. Retain NeoForge's
    // notification phase and the provenance observation normally supplied by Level.
    private static boolean writeSource(ServerLevel level, BlockPos position, int flags,
            net.minecraft.world.level.chunk.LevelChunk host) {
        var water = net.minecraft.world.level.block.Blocks.WATER.defaultBlockState();
        if (host == null || level.captureBlockSnapshots || level.isDebug() || ACTIVE.get() != null
                || SkyforgeWorldGenRegionDomainBridge.active() || SkyforgeCarverExecutionStage.active()
                || level.isOutsideBuildHeight(position))
            return level.setBlock(position, water, flags);
        if (host.getLevel() != level || host.getPos().x != position.getX() >> 4
                || host.getPos().z != position.getZ() >> 4)
            throw new IllegalStateException("Aquifer host changed at " + position);
        if (!acceptWrite(position) || !SkyforgeWorldGenRegionDomainBridge.acceptWrite(position, water)) return false;
        var old = host.setBlockState(position, water, false);
        if (old == null) return false;
        level.markAndNotifyBlock(position, host, old, water, flags, 512);
        observeCommittedBlockWrite(level, position, water, true);
        return true;
    }

    public static <T> net.minecraft.world.ticks.ScheduledTick<T> initialTick(
            Object queue, net.minecraft.world.ticks.ScheduledTick<T> tick) {
        if (tick.type() != Fluids.WATER) return tick;
        var source = INITIAL.get();
        if (source == null || source.queue() != queue || !source.position().equals(tick.pos())
                || source.due() != tick.triggerTick() || ACTIVE.get() != null) return tick;
        return new net.minecraft.world.ticks.ScheduledTick<>(tick.type(), tick.pos(),
                tick.triggerTick() + source.offset(), tick.priority(), tick.subTickOrder());
    }
    private static final String DATA_NAME = "skyforge_generated_fluid_provenance";
    private static final int MAX_TRACKED_POSITIONS = 250_000;
    private static final ThreadLocal<Context> ACTIVE = new ThreadLocal<>();
    private static final ThreadLocal<Integer> CAPTURE_FLUID_TICK_DEPTH =
            ThreadLocal.withInitial(() -> 0);
    private static final Map<ServerLevel, GeneratedFluidData> DATA_CACHE = new WeakHashMap<>();
    private static final Map<ServerLevel, Boolean> DATA_LOOKUP_COMPLETE = new WeakHashMap<>();
    private static final Map<ServerLevel, Map<SkyIslandWorldVolumeId, Counters>> COUNTERS =
            new WeakHashMap<>();

    private static final SavedData.Factory<GeneratedFluidData> DATA_FACTORY =
            new SavedData.Factory<>(GeneratedFluidData::new, GeneratedFluidData::load);

    private SkyforgeGeneratedFluidPropagationStage() {}

    /** Opens schedule/write capture only for admitted native FLUID_SPRINGS / LAKES operations. */
    static Scope openPopulation(
            WorldGenLevel level,
            SkyforgePopulationOperation operation) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(operation, "operation");
        int generationStep = operation.generationStep();
        if (generationStep
                        != net.minecraft.world.level.levelgen.GenerationStep.Decoration.FLUID_SPRINGS.ordinal()
                && generationStep
                        != net.minecraft.world.level.levelgen.GenerationStep.Decoration.LAKES.ordinal()) {
            return Scope.inactive();
        }
        if (ACTIVE.get() != null) {
            throw new IllegalStateException("nested Skyforge generated-fluid scopes are not supported");
        }
        ServerLevel serverLevel = serverLevel(level);
        BoundaryPolicy boundaryPolicy = generationStep
                        == net.minecraft.world.level.levelgen.GenerationStep.Decoration.FLUID_SPRINGS.ordinal()
                ? BoundaryPolicy.INTERIOR_SHELL
                : BoundaryPolicy.OWNER_DOMAIN;
        Context context = new Context(
                serverLevel,
                operation.volumeId(),
                Mode.CAPTURE,
                boundaryPolicy);
        ACTIVE.set(context);
        return new Scope(context);
    }

    /**
     * Opens a propagation fence if the scheduled fluid position has persisted Skyforge provenance.
     *
     * <p>A stale provenance record is removed if the current fluid no longer matches the recorded
     * registry identity.
     */
    public static boolean beginFluidTick(
            Level level,
            BlockPos position,
            FluidState state) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(position, "position");
        Objects.requireNonNull(state, "state");
        if (!(level instanceof ServerLevel serverLevel)) {
            return true;
        }
        Context active = ACTIVE.get();
        if (active != null) {
            if (active.mode() == Mode.CAPTURE && active.serverLevel() == serverLevel) {
                // Deferred LevelChunk post-processing can synchronously tick a fluid created by the
                // native feature before the population capture scope closes. The existing capture
                // scope already supplies exact-volume ownership and schedule inheritance, so do
                // not replace it with a second propagation scope. Balance this nesting in
                // endFluidTick().
                CAPTURE_FLUID_TICK_DEPTH.set(Math.addExact(CAPTURE_FLUID_TICK_DEPTH.get(), 1));
                return true;
            }
            throw new IllegalStateException("nested Skyforge generated-fluid tick scopes are not supported");
        }
        if ((state.getType() == Fluids.WATER || state.getType() == Fluids.FLOWING_WATER)
                && (SkyforgeClusterLake.fence(serverLevel, position)
                        || SkyforgeNeoForge1211SurfaceStage.isAuthoredVisibleHydrologyPosition(
                                serverLevel.dimension(), position))) {
            // AUTH-0104 channel/drop positions are a static, deterministic realization of authored
            // topology. Vanilla propagation beyond those cells is incidental discharge, not a new
            // authored outlet, so freeze the source tick rather than granting it an owner-wide flow
            // domain. Deliberate cascades/edge drops remain represented by their authored cells.
            return false;
        }
        GeneratedFluidData data = dataIfPresent(serverLevel);
        if (data == null) {
            return true;
        }
        Provenance provenance = data.provenance(position.asLong());
        if (provenance == null) {
            return true;
        }
        ResourceLocation actualFluidKey = BuiltInRegistries.FLUID.getKey(state.getType());
        if (actualFluidKey == null || !actualFluidKey.equals(provenance.fluidKey())) {
            data.remove(position.asLong());
            return true;
        }
        // Provenance must never fall back to unrestricted vanilla flow merely because startup or
        // a persistence-only verifier has not installed compiled terrain ownership yet. Freeze the
        // scheduled tick in place; its provenance remains durable and a later tick can resume once
        // the exact-volume binding is available.
        if (!SkyforgeNeoForge1211SurfaceStage.hasActiveBinding()) {
            return false;
        }
        if (!allows(
                provenance.boundaryPolicy(),
                provenance.volumeId(),
                position)) {
            data.remove(position.asLong());
            return true;
        }
        counters(serverLevel, provenance.volumeId()).propagationTicks++;
        ACTIVE.set(new Context(
                serverLevel,
                provenance.volumeId(),
                Mode.PROPAGATION,
                provenance.boundaryPolicy()));
        return true;
    }

    /** Closes the propagation scope opened at the start of one generated FlowingFluid tick. */
    public static void endFluidTick() {
        int captureDepth = CAPTURE_FLUID_TICK_DEPTH.get();
        if (captureDepth > 0) {
            if (captureDepth == 1) {
                CAPTURE_FLUID_TICK_DEPTH.remove();
            } else {
                CAPTURE_FLUID_TICK_DEPTH.set(captureDepth - 1);
            }
            Context context = ACTIVE.get();
            if (context == null || context.mode() != Mode.CAPTURE) {
                throw new IllegalStateException(
                        "generated-fluid nested capture tick outlived its population capture scope");
            }
            return;
        }

        Context context = ACTIVE.get();
        if (context != null && context.mode() == Mode.PROPAGATION) {
            ACTIVE.remove();
        }
    }

    /** Returns whether an asynchronous generated-fluid propagation scope is active. */
    public static boolean propagationActive() {
        Context context = ACTIVE.get();
        return context != null && context.mode() == Mode.PROPAGATION;
    }

    /**
     * Returns whether a block/fluid read belongs to the originating compiled exact volume.
     *
     * <p>This is intentionally based on immutable compiled occupancy, not the live Minecraft block
     * state. A carved AIR cell therefore remains part of the fluid domain while exterior air does
     * not.
     */
    public static boolean isVisible(BlockPos position) {
        Objects.requireNonNull(position, "position");
        Context context = ACTIVE.get();
        if (context == null || context.mode() != Mode.PROPAGATION) {
            return true;
        }
        boolean visible = allows(
                context.boundaryPolicy(),
                context.volumeId(),
                position);
        if (!visible) {
            counters(context.serverLevel(), context.volumeId()).hiddenBoundaryReads++;
        }
        return visible;
    }

    /** Exact-volume write fence for asynchronous generated-fluid propagation. */
    public static boolean acceptWrite(BlockPos position) {
        Objects.requireNonNull(position, "position");
        Context context = ACTIVE.get();
        if (context == null || context.mode() != Mode.PROPAGATION) {
            return true;
        }
        boolean accepted = allows(
                context.boundaryPolicy(),
                context.volumeId(),
                position);
        if (!accepted) {
            counters(context.serverLevel(), context.volumeId()).rejectedBoundaryWrites++;
        }
        return accepted;
    }

    /**
     * Captures a scheduled fluid tick while either the initial spring or one of its descendants is
     * active. Scheduling outside the compiled owner is ignored; the propagation write fence remains
     * authoritative and no exterior provenance is created.
     */
    public static void observeScheduledTick(
            BlockPos position,
            Object type) {
        Objects.requireNonNull(position, "position");
        Context context = ACTIVE.get();
        if (context == null || !(type instanceof Fluid fluid)) {
            return;
        }
        Counters counters = counters(context.serverLevel(), context.volumeId());
        if (!ownerSolid(context.volumeId(), position)) {
            counters.scheduledOutsideOwner++;
            return;
        }
        if (!allows(context.boundaryPolicy(), context.volumeId(), position)) {
            return;
        }
        counters.capturedSchedules++;
        track(
                context.serverLevel(),
                context.volumeId(),
                position,
                fluid,
                context.boundaryPolicy());
    }

    /**
     * Records a successfully committed fluid block while a spring capture/propagation scope is
     * active, and opportunistically removes stale records for tracked worlds when a block loses the
     * recorded fluid outside such a scope.
     */
    public static void observeCommittedBlockWrite(
            Level level,
            BlockPos position,
            BlockState state,
            boolean changed) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(position, "position");
        Objects.requireNonNull(state, "state");
        if (!changed || !(level instanceof ServerLevel serverLevel)) {
            return;
        }

        Context context = ACTIVE.get();
        FluidState fluidState = state.getFluidState();
        if (context != null && context.serverLevel() == serverLevel) {
            if (allows(context.boundaryPolicy(), context.volumeId(), position)) {
                if (!fluidState.isEmpty()) {
                    track(
                            serverLevel,
                            context.volumeId(),
                            position,
                            fluidState.getType(),
                            context.boundaryPolicy());
                } else {
                    GeneratedFluidData activeData = dataIfPresent(serverLevel);
                    if (activeData != null) {
                        activeData.remove(position.asLong());
                    }
                }
            }
            return;
        }

        GeneratedFluidData data;
        synchronized (DATA_CACHE) {
            data = DATA_CACHE.get(serverLevel);
        }
        if (data == null) {
            return;
        }
        Provenance provenance = data.provenance(position.asLong());
        if (provenance == null) {
            return;
        }
        ResourceLocation actual = fluidState.isEmpty()
                ? null
                : BuiltInRegistries.FLUID.getKey(fluidState.getType());
        if (!provenance.fluidKey().equals(actual)) {
            data.remove(position.asLong());
        }
    }

    /**
     * Persists provenance for a fluid block committed by an admitted native carver.
     *
     * <p>Carver fluid is allowed only in an interior owner cell by the carver write fence. Persisting
     * the same INTERIOR_SHELL policy used by native springs prevents subsequent vanilla water/lava
     * ticks from turning accepted cave fluid into incidental floating-island edge discharge.
     */
    static void observeCarverFluidWrite(
            ServerLevel level,
            SkyIslandWorldVolumeId volumeId,
            BlockPos position,
            BlockState state) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(volumeId, "volumeId");
        Objects.requireNonNull(position, "position");
        Objects.requireNonNull(state, "state");
        FluidState fluidState = state.getFluidState();
        if (fluidState.isEmpty()) {
            return;
        }
        if (!allows(BoundaryPolicy.INTERIOR_SHELL, volumeId, position)) {
            throw new IllegalStateException("carver fluid committed outside the interior owner shell");
        }
        track(level, volumeId, position, fluidState.getType(), BoundaryPolicy.INTERIOR_SHELL);
    }

    /**
     * Reconciles persisted provenance against settled live fluid state without creating chunk tickets.
     *
     * <p>Fluid propagation records are opportunistically retired on observed block writes, but a
     * scheduled tick can leave stale provenance when its final live state is reached through a path
     * that does not emit another observed mutation. Final acceptance must compare the settled world,
     * not timing-sensitive stale bookkeeping. Only already-loaded chunks are inspected; unloaded
     * provenance is preserved for ordinary runtime/reload behavior.
     */
    static int reconcileSettledFluids(
            ServerLevel level,
            SkyIslandWorldVolumeId volumeId) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(volumeId, "volumeId");
        GeneratedFluidData data = dataIfPresent(level);
        if (data == null) {
            return 0;
        }
        List<Long> stale = new ArrayList<>();
        for (var entry : data.entries.entrySet()) {
            if (!entry.getValue().volumeId().equals(volumeId)) {
                continue;
            }
            BlockPos position = BlockPos.of(entry.getKey());
            if (level.getChunkSource().getChunkNow(position.getX() >> 4, position.getZ() >> 4) == null) {
                continue;
            }
            FluidState live = level.getFluidState(position);
            ResourceLocation actual = live.isEmpty()
                    ? null
                    : BuiltInRegistries.FLUID.getKey(live.getType());
            if (!entry.getValue().fluidKey().equals(actual)) {
                stale.add(entry.getKey());
            }
        }
        stale.forEach(data::remove);
        return stale.size();
    }

    /** Development/runtime evidence for one exact volume without exposing mutable SavedData. */
    static Snapshot snapshot(
            ServerLevel level,
            SkyIslandWorldVolumeId volumeId) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(volumeId, "volumeId");
        GeneratedFluidData data = dataIfPresent(level);
        int count = 0;
        long digest = 0xcbf29ce484222325L;
        if (data != null) {
            for (var entry : data.entries.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .toList()) {
                if (!entry.getValue().volumeId().equals(volumeId)) {
                    continue;
                }
                count++;
                digest = mix(digest, entry.getKey());
                digest = mix(digest, entry.getValue().fluidKey().toString().hashCode());
                digest = mix(digest, entry.getValue().boundaryPolicy().ordinal());
            }
        }
        Counters counters = counters(level, volumeId);
        return new Snapshot(
                count,
                digest,
                counters.capturedSchedules,
                counters.scheduledOutsideOwner,
                counters.propagationTicks,
                counters.hiddenBoundaryReads,
                counters.rejectedBoundaryWrites);
    }

    /** Immutable sorted generated-fluid positions used only by runtime acceptance scans. */
    static List<TrackedFluid> trackedFluids(
            ServerLevel level,
            SkyIslandWorldVolumeId volumeId) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(volumeId, "volumeId");
        GeneratedFluidData data = dataIfPresent(level);
        if (data == null) {
            return List.of();
        }
        List<TrackedFluid> result = new ArrayList<>();
        for (var entry : data.entries.entrySet()) {
            if (entry.getValue().volumeId().equals(volumeId)) {
                result.add(new TrackedFluid(
                        entry.getKey(),
                        entry.getValue().fluidKey(),
                        entry.getValue().boundaryPolicy()));
            }
        }
        result.sort(Comparator.comparingLong(TrackedFluid::position));
        return List.copyOf(result);
    }

    private static void track(
            ServerLevel level,
            SkyIslandWorldVolumeId volumeId,
            BlockPos position,
            Fluid fluid,
            BoundaryPolicy boundaryPolicy) {
        ResourceLocation fluidKey = BuiltInRegistries.FLUID.getKey(fluid);
        if (fluidKey == null) {
            throw new IllegalStateException("generated Skyforge fluid is absent from the built-in registry");
        }
        data(level).put(
                position.asLong(),
                new Provenance(volumeId, fluidKey, boundaryPolicy));
    }

    private static boolean allows(
            BoundaryPolicy boundaryPolicy,
            SkyIslandWorldVolumeId volumeId,
            BlockPos position) {
        if (!ownerSolid(volumeId, position)) {
            return false;
        }
        return boundaryPolicy == BoundaryPolicy.OWNER_DOMAIN
                || SkyforgeNativeInteriorPlacementPolicy.isInteriorOwnerCell(volumeId, position);
    }

    private static boolean ownerSolid(
            SkyIslandWorldVolumeId volumeId,
            BlockPos position) {
        return SkyforgeNeoForge1211SurfaceStage.isSolidOwnedBy(
                        volumeId,
                        position.getX(),
                        position.getY(),
                        position.getZ())
                .orElseThrow(() -> new IllegalStateException(
                        "generated-fluid propagation requires the active compiled Skyforge terrain binding"));
    }

    @SuppressWarnings("deprecation")
    private static ServerLevel serverLevel(WorldGenLevel level) {
        if (level instanceof ServerLevel serverLevel) {
            return serverLevel;
        }
        if (level instanceof WorldGenRegion region) {
            return region.getLevel();
        }
        throw new IllegalStateException(
                "generated-fluid capture requires ServerLevel or WorldGenRegion, found " + level.getClass());
    }

    private static Counters counters(
            ServerLevel level,
            SkyIslandWorldVolumeId volumeId) {
        synchronized (COUNTERS) {
            return COUNTERS
                    .computeIfAbsent(level, ignored -> new HashMap<>())
                    .computeIfAbsent(volumeId, ignored -> new Counters());
        }
    }

    private static GeneratedFluidData data(ServerLevel level) {
        synchronized (DATA_CACHE) {
            GeneratedFluidData cached = DATA_CACHE.get(level);
            if (cached != null) {
                return cached;
            }
            GeneratedFluidData loaded = level.getDataStorage().computeIfAbsent(DATA_FACTORY, DATA_NAME);
            DATA_CACHE.put(level, loaded);
            DATA_LOOKUP_COMPLETE.put(level, true);
            return loaded;
        }
    }

    private static GeneratedFluidData dataIfPresent(ServerLevel level) {
        synchronized (DATA_CACHE) {
            if (DATA_LOOKUP_COMPLETE.containsKey(level)) {
                return DATA_CACHE.get(level);
            }
            GeneratedFluidData loaded = level.getDataStorage().get(DATA_FACTORY, DATA_NAME);
            DATA_LOOKUP_COMPLETE.put(level, true);
            if (loaded != null) {
                DATA_CACHE.put(level, loaded);
            }
            return loaded;
        }
    }

    private static long mix(long digest, long value) {
        long mixed = digest;
        for (int shift = 0; shift < Long.SIZE; shift += Byte.SIZE) {
            mixed ^= (value >>> shift) & 0xffL;
            mixed *= 0x100000001b3L;
        }
        return mixed;
    }

    enum Mode {
        CAPTURE,
        PROPAGATION
    }

    enum BoundaryPolicy {
        OWNER_DOMAIN,
        INTERIOR_SHELL;

        static BoundaryPolicy decode(String value) {
            if (value == null || value.isBlank()) {
                // Provenance created before SF-IMP-0078 used the historical exact-owner fence.
                return OWNER_DOMAIN;
            }
            try {
                return valueOf(value);
            } catch (IllegalArgumentException ignored) {
                return OWNER_DOMAIN;
            }
        }
    }

    private record Context(
            ServerLevel serverLevel,
            SkyIslandWorldVolumeId volumeId,
            Mode mode,
            BoundaryPolicy boundaryPolicy) {
        private Context {
            Objects.requireNonNull(serverLevel, "serverLevel");
            Objects.requireNonNull(volumeId, "volumeId");
            Objects.requireNonNull(mode, "mode");
            Objects.requireNonNull(boundaryPolicy, "boundaryPolicy");
        }
    }

    record Provenance(
            SkyIslandWorldVolumeId volumeId,
            ResourceLocation fluidKey,
            BoundaryPolicy boundaryPolicy) {
        Provenance {
            Objects.requireNonNull(volumeId, "volumeId");
            Objects.requireNonNull(fluidKey, "fluidKey");
            Objects.requireNonNull(boundaryPolicy, "boundaryPolicy");
        }
    }

    record Snapshot(
            int trackedPositions,
            long digest,
            long capturedSchedules,
            long scheduledOutsideOwner,
            long propagationTicks,
            long hiddenBoundaryReads,
            long rejectedBoundaryWrites) {}

    record TrackedFluid(
            long position,
            ResourceLocation fluidKey,
            BoundaryPolicy boundaryPolicy) {
        TrackedFluid {
            Objects.requireNonNull(fluidKey, "fluidKey");
            Objects.requireNonNull(boundaryPolicy, "boundaryPolicy");
        }
    }

    private static final class Counters {
        private long capturedSchedules;
        private long scheduledOutsideOwner;
        private long propagationTicks;
        private long hiddenBoundaryReads;
        private long rejectedBoundaryWrites;
    }

    static final class Scope implements AutoCloseable {
        private final Context context;
        private boolean closed;

        private Scope(Context context) {
            this.context = context;
        }

        static Scope inactive() {
            return new Scope(null);
        }

        void requireActive() {
            if (closed) {
                throw new IllegalStateException("generated-fluid scope is closed");
            }
            if (context != null && ACTIVE.get() != context) {
                throw new IllegalStateException("generated-fluid scope changed before completion");
            }
        }

        @Override
        public void close() {
            if (closed) {
                throw new IllegalStateException("generated-fluid scope already closed");
            }
            closed = true;
            if (context != null) {
                if (ACTIVE.get() != context) {
                    throw new IllegalStateException("generated-fluid scope changed before close");
                }
                if (context.mode() == Mode.CAPTURE && CAPTURE_FLUID_TICK_DEPTH.get() != 0) {
                    throw new IllegalStateException(
                            "generated-fluid population capture closed during a synchronous fluid tick");
                }
                ACTIVE.remove();
            }
        }
    }

    private static final class GeneratedFluidData extends SavedData {
        private final Map<Long, Provenance> entries = new HashMap<>();

        private GeneratedFluidData() {}

        private static GeneratedFluidData load(
                CompoundTag tag,
                HolderLookup.Provider registries) {
            GeneratedFluidData data = new GeneratedFluidData();
            ListTag list = tag.getList("entries", Tag.TAG_COMPOUND);
            if (list.size() > MAX_TRACKED_POSITIONS) {
                throw new IllegalStateException(
                        "Skyforge generated-fluid provenance exceeds safety cap: " + list.size());
            }
            for (int index = 0; index < list.size(); index++) {
                CompoundTag entry = list.getCompound(index);
                String fluidText = entry.getString("fluid");
                ResourceLocation fluidKey = ResourceLocation.tryParse(fluidText);
                if (fluidKey == null || !BuiltInRegistries.FLUID.containsKey(fluidKey)) {
                    continue;
                }
                SkyIslandWorldVolumeId volumeId = new SkyIslandWorldVolumeId(
                        entry.getLong("rootSeed"),
                        entry.getString("group"),
                        entry.getInt("groupOrdinal"),
                        entry.getInt("memberOrdinal"),
                        entry.getLong("geometrySeed"));
                BoundaryPolicy boundaryPolicy =
                        BoundaryPolicy.decode(entry.getString("boundaryPolicy"));
                data.entries.put(
                        entry.getLong("position"),
                        new Provenance(volumeId, fluidKey, boundaryPolicy));
            }
            return data;
        }

        private Provenance provenance(long position) {
            return entries.get(position);
        }

        private void put(long position, Provenance provenance) {
            Provenance existing = entries.get(position);
            if (provenance.equals(existing)) {
                return;
            }
            if (existing == null && entries.size() >= MAX_TRACKED_POSITIONS) {
                throw new IllegalStateException(
                        "Skyforge generated-fluid provenance reached safety cap "
                                + MAX_TRACKED_POSITIONS);
            }
            entries.put(position, provenance);
            setDirty();
        }

        private void remove(long position) {
            if (entries.remove(position) != null) {
                setDirty();
            }
        }

        @Override
        public CompoundTag save(
                CompoundTag tag,
                HolderLookup.Provider registries) {
            ListTag list = new ListTag();
            entries.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .forEach(entry -> {
                        Provenance provenance = entry.getValue();
                        SkyIslandWorldVolumeId volumeId = provenance.volumeId();
                        CompoundTag encoded = new CompoundTag();
                        encoded.putLong("position", entry.getKey());
                        encoded.putLong("rootSeed", volumeId.archipelagoRootSeed());
                        encoded.putString("group", volumeId.groupIdentifier());
                        encoded.putInt("groupOrdinal", volumeId.groupOrdinal());
                        encoded.putInt("memberOrdinal", volumeId.memberOrdinal());
                        encoded.putLong("geometrySeed", volumeId.geometrySeed());
                        encoded.putString("fluid", provenance.fluidKey().toString());
                        encoded.putString("boundaryPolicy", provenance.boundaryPolicy().name());
                        list.add(encoded);
                    });
            tag.put("entries", list);
            return tag;
        }
    }
}
