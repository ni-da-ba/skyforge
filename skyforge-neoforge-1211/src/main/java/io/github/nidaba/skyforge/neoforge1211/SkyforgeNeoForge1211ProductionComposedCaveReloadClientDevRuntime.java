package io.github.nidaba.skyforge.neoforge1211;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** ClientLevel half of the SF-IMP-0068 persisted production composed-cave proof. */
@EventBusSubscriber(modid = SkyforgeNeoForge1211Mod.MOD_ID, value = Dist.CLIENT)
final class SkyforgeNeoForge1211ProductionComposedCaveReloadClientDevRuntime {
    private static final System.Logger LOGGER =
            System.getLogger(SkyforgeNeoForge1211ProductionComposedCaveReloadClientDevRuntime.class.getName());
    private static final long CLIENT_TIMEOUT_NANOS = 90_000_000_000L;
    private static boolean proofComplete;
    private static boolean backupRequested;
    private static long firstClientTickNanos = Long.MIN_VALUE;

    private SkyforgeNeoForge1211ProductionComposedCaveReloadClientDevRuntime() {}

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        if (proofComplete || !SkyforgeNeoForge1211ProductionComposedCaveReloadDevRuntime.enabled()) {
            return;
        }
        if (firstClientTickNanos == Long.MIN_VALUE) {
            firstClientTickNanos = System.nanoTime();
        }
        if (!backupRequested && SkyforgeAutomatedAcceptanceHarness.clientMode()) {
            var client = Minecraft.getInstance();
            String directory = switch (SkyforgeAutomatedAcceptanceHarness.caseId()) {
                case "dr-40-production-ecology-reload" -> "run-dr40-auto-b";
                case "dr-50-integrated-region-reload" -> "run-dr50-auto-b";
                default -> "";
            };
            // Only the two disposable server-B saves opened by the automated reload tasks.
            if (!directory.isEmpty() && directory.equals(client.gameDirectory.getAbsoluteFile()
                    .toPath().normalize().getFileName().toString())
                    && client.screen instanceof BackupConfirmScreen screen
                    && screen.getTitle().equals(Component.translatable("selectWorld.backupQuestion.experimental"))) {
                for (var child : screen.children()) {
                    if (child instanceof Button button && button.active && button.visible
                            && button.getMessage().equals(Component.translatable("selectWorld.backupJoinConfirmButton"))) {
                        backupRequested = true;
                        LOGGER.log(System.Logger.Level.INFO, "Backing up disposable experimental reload fixture");
                        button.onPress();
                        return;
                    }
                }
            }
        }
        if (SkyforgeAutomatedAcceptanceHarness.clientMode()
                && System.nanoTime() - firstClientTickNanos > CLIENT_TIMEOUT_NANOS) {
            var client = Minecraft.getInstance();
            var screen = client.screen;
            SkyforgeAutomatedAcceptanceHarness.failClientCase(
                    "SF-IMP-0068 reload client did not reach production composed-cave verification within 90 seconds"
                            + ", level=" + (client.level != null) + ", server=" + (client.getSingleplayerServer() != null)
                            + ", screen=" + (screen == null ? "none" : screen.getClass().getName()
                            + ", title=" + screen.getTitle() + ", children=" + screen.children().stream()
                            .filter(net.minecraft.client.gui.components.AbstractWidget.class::isInstance)
                            .map(w -> ((net.minecraft.client.gui.components.AbstractWidget) w).getMessage().toString())
                            .toList()));
        }

        var expectation = SkyforgeNeoForge1211ProductionComposedCaveReloadDevRuntime.clientExpectation();
        if (expectation == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return;
        }

        BlockPos nativeOnly = BlockPos.of(expectation.nativeOnlyPosition());
        BlockPos mouth = BlockPos.of(expectation.mouthPosition());
        BlockPos outward = BlockPos.of(expectation.outwardPosition());
        BlockPos base = BlockPos.of(expectation.basePosition());
        java.util.List<BlockPos> requiredPositions = new java.util.ArrayList<>(
                java.util.List.of(nativeOnly, mouth, outward, base));
        for (var biome : expectation.dr40Biomes()) {
            requiredPositions.addAll(SkyforgeNeoForge1211ProductionComposedCaveReloadDevRuntime
                    .biomeReadCorners(biome.position()));
        }
        if (expectation.dr50() != null) {
            requiredPositions.add(expectation.dr50().materialPosition());
            requiredPositions.add(expectation.dr50().hydrologyPosition());
        }
        for (BlockPos position : requiredPositions) {
            if (!minecraft.level.getChunkSource().hasChunk(
                    SectionPos.blockToSectionCoord(position.getX()),
                    SectionPos.blockToSectionCoord(position.getZ()))) {
                return;
            }
        }

        for (var biomeExpectation : expectation.dr40Biomes()) {
            if (!minecraft.level.getBiome(biomeExpectation.position()).is(biomeExpectation.biome())) {
                throw new IllegalStateException(
                        "DR-40 ClientLevel lost persisted ecology biome at "
                                + biomeExpectation.position()
                                + ": expected=" + biomeExpectation.biome().location()
                                + ", actual=" + minecraft.level.getBiome(biomeExpectation.position()));
            }
        }

        if (expectation.dr50() != null) {
            var dr50 = expectation.dr50();
            if (!minecraft.level.getBlockState(dr50.materialPosition()).is(net.minecraft.world.level.block.Blocks.IRON_ORE)
                    || !minecraft.level.getBlockState(dr50.hydrologyPosition()).is(net.minecraft.world.level.block.Blocks.WATER)) {
                throw new IllegalStateException("DR-50 ClientLevel lost persisted material or hydrology state");
            }
        }

        var nativeOnlyState = minecraft.level.getBlockState(nativeOnly);
        var mouthState = minecraft.level.getBlockState(mouth);
        var outwardState = minecraft.level.getBlockState(outward);
        var baseState = minecraft.level.getBlockState(base);
        if (!nativeOnlyState.equals(expectation.nativeOnlyState())
                || !mouthState.equals(expectation.mouthState())
                || !outwardState.equals(expectation.outwardState())
                || !baseState.equals(expectation.baseState())) {
            throw new IllegalStateException(
                    "SF-IMP-0068 ClientLevel disagreed with persisted production cave union: nativeOnly="
                            + nativeOnlyState + ", mouth=" + mouthState
                            + ", outward=" + outwardState + ", base=" + baseState);
        }

        proofComplete = true;
        LOGGER.log(
                System.Logger.Level.INFO,
                "SF-IMP-0068 RELOAD CLIENT PASS: nativeOnly=" + nativeOnly
                        + ", mouth=" + mouth + ", outward=" + outward + ", base=" + base + ".");

        java.util.Map<String, Object> clientEvidence = new java.util.LinkedHashMap<>();
        clientEvidence.put("reloadClientPass", true);
        clientEvidence.put("clientNativeOnlyPos", Long.toString(nativeOnly.asLong()));
        clientEvidence.put("clientNativeOnlyState", nativeOnlyState.toString());
        clientEvidence.put("clientMouthState", mouthState.toString());
        clientEvidence.put("clientOutwardState", outwardState.toString());
        clientEvidence.put("clientBaseState", baseState.toString());
        if (!expectation.dr40Biomes().isEmpty()) {
            clientEvidence.put("dr40ReloadClientBiomePass", true);
        }
        if (expectation.dr50() != null) {
            clientEvidence.put("dr50ReloadClientPass", true);
        }
        SkyforgeAutomatedAcceptanceHarness.completeClientCase(clientEvidence);
        if (SkyforgeAutomatedAcceptanceHarness.clientMode()) {
            // The proof file is durably written before this point. Ordinarily Minecraft.stop()
            // shuts down the integrated server within a few seconds, but headless CI has
            // occasionally remained alive indefinitely after an otherwise complete ClientLevel
            // PASS. Keep graceful shutdown as the primary path, with a development-only bounded
            // fallback so acceptance never depends on a wedged UI/audio process after proof.
            Thread exitFallback = new Thread(() -> {
                try {
                    Thread.sleep(5_000L);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    return;
                }
                Runtime.getRuntime().halt(0);
            }, "skyforge-sf-imp-0068-client-pass-exit");
            exitFallback.setDaemon(true);
            exitFallback.start();
            minecraft.stop();
        }
    }
}
