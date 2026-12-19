package dev.ringworld.client;

import dev.ringworld.RingWorldMod;
import dev.ringworld.client.mixin.ConfirmScreenAccessor;
import dev.ringworld.world.RingWorldConfig;
import dev.ringworld.world.RingWorldSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.tabs.TabNavigationBar;
import dev.ringworld.client.compat.Screenshot;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;

/**
 * Menu-only graphical acceptance fixture for the immutable RingWorld layout
 * editor. It is intentionally inert unless {@value #ENABLE_PROPERTY} is
 * supplied and never calls CreateWorldScreen's create-level action.
 */
public final class RingWorldCreationUiTestClient {
    public static final String ENABLE_PROPERTY = "ringworld.creationUiTest";
    private static final int REQUIRED_FRAMEBUFFER_WIDTH = 1_920;
    private static final int NARROW_FRAMEBUFFER_WIDTH = 1_280;
    private static final int MINIMUM_FRAMEBUFFER_HEIGHT = 1_080;
    private static final int SCALE_FOUR_LOGICAL_WIDTH = 480;
    private static final int MINIMUM_SCALE_FOUR_LOGICAL_HEIGHT = 270;
    private static final int SETTLE_FRAMES = 3;
    private static final int STARTUP_SETTLE_FRAMES = 120;
    private static final int TIMEOUT_TICKS = 1_200;
    private static final int CAPTURE_COUNT = 26;

    private static RingWorldCreationUiTestClient activeFixture;

    private long renderedFrames;
    private long readyAfterFrame;
    private int stage;
    private int ticks;
    private boolean windowResizeRequested;
    private boolean titleScreenObserved;
    private boolean menuRequestSubmitted;
    private boolean capturePending;
    private boolean finished;
    private int capturesSaved;
    private long firstSeedPreviewHash = Long.MIN_VALUE;
    private boolean firstSeedRequested;
    private boolean firstSeedEditCancelled;
    private boolean firstSeedReadyObserved;
    private boolean secondSeedReadyObserved;

    public boolean enabled() {
        return Boolean.getBoolean(ENABLE_PROPERTY);
    }

    /**
     * Creates only Minecraft's Create World menu. The fixture stops before
     * its real confirmation could ever return to the normal world-create path.
     */
    public boolean startMenuIfEnabled(Minecraft client) {
        if (!enabled()) return false;
        if (finished) return true;
        activeFixture = this;
        if (client.level != null) {
            fail(client, "a level was already active; the creation UI fixture is menu-only");
            return true;
        }
        if (!windowResizeRequested) {
            setGuiScale(client, 1);
            if (!hasRequiredFramebuffer(client)) {
                resizeFramebuffer(client, REQUIRED_FRAMEBUFFER_WIDTH, MINIMUM_FRAMEBUFFER_HEIGHT);
            }
            windowResizeRequested = true;
            RingWorldMod.LOGGER.info("[creation-ui-test] normalizing a 1920-wide framebuffer from {}x{} pixels",
                    client.getWindow().getWidth(), client.getWindow().getHeight());
            arm();
            return true;
        }
        if (hasRequiredFramebuffer(client) && !menuRequestSubmitted
                && client.screen instanceof TitleScreen) {
            if (!titleScreenObserved) {
                titleScreenObserved = true;
                readyAfterFrame = renderedFrames + STARTUP_SETTLE_FRAMES;
                return true;
            }
            if (!settled()) return true;
            // Vanilla may retain a loading screen while it prepares the
            // world-creation context. Stage zero waits for the real screen
            // and its injected footer instead of submitting another request.
            menuRequestSubmitted = true;
            RingWorldMod.LOGGER.info("[creation-ui-test] framebuffer ready; opening Create World");
            CreateWorldScreen.openFresh(client, client.screen);
            arm();
        }
        return true;
    }

    public boolean tick(Minecraft client) {
        if (!enabled()) return false;
        if (finished) return true;
        activeFixture = this;
        if (client.level != null) return fail(client, "a level became active during the menu-only fixture");
        if (++ticks > TIMEOUT_TICKS) return fail(client, "timed out in stage " + stage
                + "; framebuffer=" + client.getWindow().getWidth() + "x" + client.getWindow().getHeight()
                + ", window=" + client.getWindow().getScreenWidth() + "x" + client.getWindow().getScreenHeight()
                + ", screen=" + (client.screen == null ? "none" : client.screen.getClass().getSimpleName())
                + ", menuRequestSubmitted=" + menuRequestSubmitted);
        if (capturePending || !settled()) return true;

        switch (stage) {
            case 0 -> openLayoutFromFooter(client);
            case 1 -> captureDefaultAndChangeScale(client, 1, "creation-ui-02-default-scale1", 2);
            case 2 -> captureDefaultAndChangeScale(client, 2, "creation-ui-03-default-scale2", 3);
            case 3 -> captureDefaultAndChangeScale(client, 3, "creation-ui-04-default-scale3", 4);
            case 4 -> captureScaleFourAndOpenSeedPreview(client);
            case 5 -> captureFirstSeedPreview(client);
            case 6 -> captureSecondSeedPreviewAndOpenRim(client);
            case 7 -> captureRimScaleFourAndNarrow(client);
            case 8 -> captureRimNarrowAndReturn(client);
            case 9 -> captureGenerationDefaults(client);
            case 10 -> captureGenerationSelection(client);
            case 11 -> captureNarrowAndInvalidate(client);
            case 12 -> captureInvalidAndSelectSmall(client);
            case 13 -> captureSmallAndSelectMedium(client);
            case 14 -> captureMediumAndSelectLarge(client);
            case 15 -> captureLargeAndPrepareCustom(client);
            case 16 -> captureCustomAndConfirm(client);
            case 17 -> captureConfirmationAndAccept(client);
            case 18 -> verifyAppliedFooterAndOpenNewEditor(client);
            case 19 -> captureNewRing(client);
            case 20 -> captureNewTerrain(client);
            case 21 -> captureNewWalls(client);
            case 22 -> captureNewSky(client);
            case 23 -> captureNewPreview(client);
            case 24 -> captureNewCompactWalls(client);
            case 25 -> verifyNewApplyAndOpenWorldTab(client);
            case 26 -> captureVanillaSeedApplied(client);
            default -> { }
        }
        return true;
    }

    private void captureScaleFourAndOpenSeedPreview(Minecraft client) {
        RingWorldCreationScreen screen = creationScreen(client);
        if (screen == null || !hasLogicalSize(
                client, SCALE_FOUR_LOGICAL_WIDTH, MINIMUM_SCALE_FOUR_LOGICAL_HEIGHT)) {
            fail(client, "GUI scale 4 did not produce a 480-wide layout at least 270 pixels tall");
            return;
        }
        capture(client, "creation-ui-05-default-scale4", () -> {
            screen.ringworld$automationOpenSeedPreview();
            armAndAdvance();
        });
    }

    private void captureFirstSeedPreview(Minecraft client) {
        if (!(client.screen instanceof RingSeedPreviewScreen screen)) {
            fail(client, "the seed preview screen did not open");
            return;
        }
        if (!firstSeedRequested) {
            firstSeedRequested = true;
            screen.ringworld$automationSetSeed("1234");
            arm();
            return;
        }
        if (!firstSeedEditCancelled) {
            if (!screen.ringworld$automationGenerating()) return;
            int cancellations = screen.ringworld$automationCancellationCount();
            screen.ringworld$automationSetSeed("12345");
            if (screen.ringworld$automationCancellationCount() <= cancellations) {
                fail(client, "editing the seed did not cancel its in-flight preview");
                return;
            }
            firstSeedEditCancelled = true;
            arm();
            return;
        }
        if (!screen.ringworld$automationReady()) return;
        if (!firstSeedReadyObserved) {
            firstSeedReadyObserved = true;
            arm();
            return;
        }
        firstSeedPreviewHash = screen.ringworld$automationPreviewHash();
        RingWorldMod.LOGGER.info(
                "[creation-ui-test] seed-preview seed=12345 identity={} aspect={} centeredSeam=true",
                Long.toUnsignedString(firstSeedPreviewHash, 16),
                screen.ringworld$automationAspectLabel());
        capture(client, "creation-ui-06-seed-preview-12345-scale4", () -> {
            screen.ringworld$automationSetSeed("67890");
            armAndAdvance();
        });
    }

    private void captureSecondSeedPreviewAndOpenRim(Minecraft client) {
        if (!(client.screen instanceof RingSeedPreviewScreen screen)
                || !screen.ringworld$automationReady()) return;
        if (!secondSeedReadyObserved) {
            secondSeedReadyObserved = true;
            arm();
            return;
        }
        long secondHash = screen.ringworld$automationPreviewHash();
        if (secondHash == firstSeedPreviewHash) {
            fail(client, "changing the world seed did not replace the preview identity");
            return;
        }
        RingWorldMod.LOGGER.info(
                "[creation-ui-test] seed-preview seed=67890 identity={} aspect={} centeredSeam=true",
                Long.toUnsignedString(secondHash, 16), screen.ringworld$automationAspectLabel());
        capture(client, "creation-ui-07-seed-preview-67890-scale4", () -> {
            screen.ringworld$automationDone();
            if (!screen.ringworld$automationReleased()) {
                fail(client, "normal seed-preview close did not release its texture and worker");
                return;
            }
            RingWorldCreationScreen parent = creationScreen(client);
            if (parent == null) {
                fail(client, "seed preview did not return to the layout editor");
                return;
            }
            RingWorldMod.LOGGER.info(
                    "[creation-ui-test] preview-teardown editCancellation=true "
                            + "textureReleased=true normalClose=true");
            parent.ringworld$automationOpenRimEditor();
            armAndAdvance();
        });
    }

    private void captureRimScaleFourAndNarrow(Minecraft client) {
        if (!(client.screen instanceof RingWallStyleScreen screen)
                || !hasLogicalSize(client, SCALE_FOUR_LOGICAL_WIDTH,
                        MINIMUM_SCALE_FOUR_LOGICAL_HEIGHT)
                || !screen.ringworld$automationHasPreview()
                || !screen.ringworld$automationHasStyle(
                        dev.ringworld.world.RingWallStyle.DEFAULT)) {
            fail(client, "the default rim editor did not fit the scale-4 layout");
            return;
        }
        capture(client, "creation-ui-08-rim-default-scale4", () -> {
            screen.ringworld$automationApplyPreset(
                    dev.ringworld.world.RingWallStyle.Preset.OVERGROWN_RUIN);
            resizeFramebuffer(client, NARROW_FRAMEBUFFER_WIDTH, MINIMUM_FRAMEBUFFER_HEIGHT);
            armAndAdvance();
        });
    }

    private void captureRimNarrowAndReturn(Minecraft client) {
        if (!(client.screen instanceof RingWallStyleScreen screen)
                || !hasLogicalSize(client, NARROW_FRAMEBUFFER_WIDTH / 4,
                        MINIMUM_SCALE_FOUR_LOGICAL_HEIGHT)
                || !screen.ringworld$automationHasPreview()
                || !screen.ringworld$automationHasStyle(
                        dev.ringworld.world.RingWallStyle.Preset.OVERGROWN_RUIN.style())) {
            fail(client, "the Overgrown rim preset did not survive the 320-wide resize");
            return;
        }
        capture(client, "creation-ui-09-rim-overgrown-narrow-scale4", () -> {
            screen.ringworld$automationUse();
            RingWorldCreationScreen parent = creationScreen(client);
            if (parent == null || !parent.ringworld$automationHasWallStyle(
                    dev.ringworld.world.RingWallStyle.Preset.OVERGROWN_RUIN.style())) {
                fail(client, "the rim editor did not return its selected style");
                return;
            }
            parent.ringworld$automationOpenGeneration();
            armAndAdvance();
        });
    }

    private void captureGenerationDefaults(Minecraft client) {
        if (!(client.screen instanceof RingWorldGenerationScreen screen)) {
            fail(client, "generation editor did not open"); return;
        }
        capture(client, "creation-ui-18-generation-default-narrow-scale4", () -> {
            boolean before = screen.ringworld$automationNetherTorus();
            screen.ringworld$automationToggleTorus();
            if ((before == screen.ringworld$automationNetherTorus()) != RingWorldConfig.netherTorusOverridden()) {
                fail(client, "generation page did not respect the Nether launch override"); return;
            }
            screen.ringworld$automationSelect(dev.ringworld.world.RingWorldGenerationSettings.DEFAULT
                    .withAtlasFidelity(dev.ringworld.world.RingAtlasFidelity.HIGH)
                    .withLayout(dev.ringworld.world.RingWorldLayout.ARCHIPELAGO)
                    .withContinuousRiver(true).withMoreStructures(true));
            armAndAdvance();
        });
    }

    private void captureGenerationSelection(Minecraft client) {
        if (!(client.screen instanceof RingWorldGenerationScreen screen)) {
            fail(client, "generation editor disappeared"); return;
        }
        var selected = screen.ringworld$automationSettings();
        capture(client, "creation-ui-19-generation-selected-narrow-scale4", () -> {
            screen.ringworld$automationApply();
            RingWorldCreationScreen parent = creationScreen(client);
            if (parent == null || !parent.ringworld$automationGenerationSettings().equals(selected)
                    || parent.ringworld$automationNetherTorus() != screen.ringworld$automationNetherTorus()) {
                fail(client, "generation editor did not retain its selection"); return;
            }
            parent.ringworld$automationPressLarge();
            if (!parent.ringworld$automationMonumentRequested()) parent.ringworld$automationToggleMonument();
            armAndAdvance();
        });
    }

    private void captureNarrowAndInvalidate(Minecraft client) {
        RingWorldCreationScreen screen = creationScreen(client);
        if (screen == null || !hasLogicalSize(
                client, NARROW_FRAMEBUFFER_WIDTH / 4, MINIMUM_SCALE_FOUR_LOGICAL_HEIGHT)
                || !screen.ringworld$automationHasLayout(32_768, 512, 160)
                || !screen.ringworld$automationMonumentRequested()
                || !hasMetric(screen, "Lap: 32,768÷4.317 = 2h 06m")) {
            fail(client, "the compact editor did not retain the Large draft at 320-wide scale 4");
            return;
        }
        capture(client, "creation-ui-10-large-narrow-scale4", () -> {
            screen.ringworld$automationSetLayout(1_001, 127, 31);
            armAndAdvance();
        });
    }

    private void captureInvalidAndSelectSmall(Minecraft client) {
        RingWorldCreationScreen screen = creationScreen(client);
        if (screen == null || screen.ringworld$automationCanApply()
                || screen.ringworld$automationValidationMessageCount() != 5) {
            fail(client, "the invalid layout did not expose all five expected validation errors");
            return;
        }
        capture(client, "creation-ui-11-invalid-five-errors-narrow-scale4", () -> {
            resizeFramebuffer(client, REQUIRED_FRAMEBUFFER_WIDTH, MINIMUM_FRAMEBUFFER_HEIGHT);
            armAndAdvance();
        });
    }

    private void captureSmallAndSelectMedium(Minecraft client) {
        RingWorldCreationScreen screen = creationScreen(client);
        if (screen != null && !screen.ringworld$automationHasLayout(2_048, 128, 160)) {
            screen.ringworld$automationPressSmall();
            arm();
            return;
        }
        if (screen == null || !screen.ringworld$automationCanApply()
                || !screen.ringworld$automationHasLayout(2_048, 128, 160)
                || screen.ringworld$automationMonumentAvailable()
                || screen.ringworld$automationMonumentRequested()
                || !hasMetric(screen, "Lap: 2,048÷4.317 = 7m 54s")
                || !hasMetric(screen, "Chunks: 128×8 = 1,024")
                || !hasMetric(screen, "Small is experimental: portal may need mining")) {
            fail(client, "the Small preset or its live maths/monument state was incorrect");
            return;
        }
        capture(client, "creation-ui-12-small-scale4", () -> {
            screen.ringworld$automationPressMedium();
            armAndAdvance();
        });
    }

    private void captureMediumAndSelectLarge(Minecraft client) {
        RingWorldCreationScreen screen = creationScreen(client);
        if (screen == null || !screen.ringworld$automationCanApply()
                || !screen.ringworld$automationHasLayout(
                        RingWorldSettings.DEFAULT_CIRCUMFERENCE,
                        RingWorldSettings.DEFAULT_WIDTH,
                        RingWorldSettings.DEFAULT_WALL_HEIGHT)
                || !screen.ringworld$automationMonumentAvailable()
                || !hasMetric(screen, "Lap: 16,384÷4.317 = 1h 03m")) {
            fail(client, "the Medium preset or its live maths was incorrect");
            return;
        }
        capture(client, "creation-ui-13-medium-scale4", () -> {
            screen.ringworld$automationPressLarge();
            armAndAdvance();
        });
    }

    private void captureLargeAndPrepareCustom(Minecraft client) {
        RingWorldCreationScreen screen = creationScreen(client);
        if (screen == null || !screen.ringworld$automationCanApply()
                || !screen.ringworld$automationHasLayout(32_768, 512, 160)
                || !hasMetric(screen, "Lap: 32,768÷4.317 = 2h 06m")) {
            fail(client, "the Large preset or its live maths was incorrect");
            return;
        }
        capture(client, "creation-ui-14-large-scale4", () -> {
            screen.ringworld$automationSetLayout(4_096, 640, 192);
            if (!screen.ringworld$automationMonumentRequested()) {
                screen.ringworld$automationToggleMonument();
            }
            screen.ringworld$automationPressSavedConfig();
            if (!screen.ringworld$automationHasLayout(16_384, 256, 160)
                    || screen.ringworld$automationNetherTorus() != RingWorldConfig.load().netherTorus()
                    || screen.ringworld$automationMonumentRequested()) {
                fail(client, "Reset did not restore dimensions and monument choice together");
                return;
            }
            screen.ringworld$automationSetLayout(4_096, 640, 192);
            screen.ringworld$automationToggleMonument();
            screen.ringworld$automationCycleSky();
            screen.ringworld$automationCycleSun();
            armAndAdvance();
        });
    }

    private void captureCustomAndConfirm(Minecraft client) {
        RingWorldCreationScreen screen = creationScreen(client);
        if (screen == null || !screen.ringworld$automationCanApply()
                || !screen.ringworld$automationHasLayout(4_096, 640, 192)
                || !screen.ringworld$automationMonumentRequested()
                || !screen.ringworld$automationHasSkyProfile(
                        dev.ringworld.world.RingSkyProfile.Backdrop.NIGHT,
                        dev.ringworld.world.RingSkyProfile.LightSource.LARGE)) {
            fail(client, "the custom monument/Night/Large-sun layout was not applied");
            return;
        }
        capture(client, "creation-ui-15-custom-monument-night-large-scale4", () -> {
            screen.ringworld$automationApply();
            armAndAdvance();
        });
    }

    private void captureConfirmationAndAccept(Minecraft client) {
        if (!(client.screen instanceof ConfirmScreen confirm)
                || !"Use layout".equals(((ConfirmScreenAccessor) confirm)
                        .ringworld$exitButtons().getFirst().getMessage().getString())) {
            fail(client, "the real layout confirmation screen was not opened");
            return;
        }
        capture(client, "creation-ui-16-confirm-layout-scale4", () -> {
            ((ConfirmScreenAccessor) confirm).ringworld$exitButtons().getFirst()
                    .onPress();
            armAndAdvance();
        });
    }

    /** Called after every actual client frame, including menus on both loaders. */
    public static void frameRendered() {
        RingWorldCreationUiTestClient fixture = activeFixture;
        if (fixture != null && fixture.enabled()) fixture.renderedFrames++;
    }

    private void openLayoutFromFooter(Minecraft client) {
        if (!(client.screen instanceof CreateWorldScreen screen)
                || !(screen instanceof RingWorldCreationScreen.LayoutButtonOwner owner)
                || !owner.ringworld$layoutButtonReadyForAutomation()) return;
        capture(client, "creation-ui-01-footer-scale1", () -> {
            owner.ringworld$openLayoutEditorForAutomation();
            armAndAdvance();
        });
    }

    private void captureDefaultAndChangeScale(
            Minecraft client, int scale, String name, int nextScale) {
        RingWorldCreationScreen screen = creationScreen(client);
        int expectedWidth = REQUIRED_FRAMEBUFFER_WIDTH / scale;
        int minimumHeight = MINIMUM_FRAMEBUFFER_HEIGHT / scale;
        if (screen == null || !hasLogicalSize(client, expectedWidth, minimumHeight)) {
            fail(client, "GUI scale " + scale + " did not keep the creation editor "
                    + expectedWidth + " pixels wide and at least " + minimumHeight + " pixels tall");
            return;
        }
        capture(client, name, () -> {
            setGuiScale(client, nextScale);
            armAndAdvance();
        });
    }

    private void verifyAppliedFooterAndOpenNewEditor(Minecraft client) {
        if (!(client.screen instanceof CreateWorldScreen screen)
                || !(screen instanceof RingWorldCreationScreen.LayoutButtonOwner owner)
                || !"RingWorld: Custom".equals(owner.ringworld$layoutButtonMessageForAutomation().getString())) {
            fail(client, "the accepted confirmation did not refresh the real Create World footer");
            return;
        }
        capture(client, "creation-ui-17-footer-applied-scale4", () -> {
            owner.ringworld$openNewEditorForAutomation();
            armAndAdvance();
        });
    }

    private void captureNewRing(Minecraft client) {
        if (!(client.screen instanceof RingWorldEditorScreen editor)) {
            fail(client, "the real footer did not open the new editor"); return;
        }
        capture(client, "creation-ui-20-new-ring", () -> {
            editor.ringworld$automationTab("TERRAIN"); armAndAdvance();
        });
    }

    private boolean expectedTorus;

    private void captureNewTerrain(Minecraft client) {
        if (!(client.screen instanceof RingWorldEditorScreen editor)) {
            fail(client, "the new terrain page was not retained"); return;
        }
        capture(client, "creation-ui-21-new-terrain", () -> {
            boolean before = RingWorldConfig.load().netherTorus();
            expectedTorus = RingWorldConfig.netherTorusOverridden() ? before : !before;
            editor.ringworld$automationToggleTorus();
            if (editor.ringworld$automationNetherTorus() != expectedTorus
                    || RingWorldConfig.load().netherTorus() != before) {
                fail(client, "Nether choice did not stay in the terrain draft"); return;
            }
            editor.ringworld$automationTab("WALLS"); armAndAdvance();
        });
    }

    private void captureNewWalls(Minecraft client) {
        if (!(client.screen instanceof RingWorldEditorScreen editor)) {
            fail(client, "the new walls page was not retained"); return;
        }
        capture(client, "creation-ui-22-new-walls", () -> {
            editor.ringworld$automationTab("SKY"); armAndAdvance();
        });
    }

    private void captureNewSky(Minecraft client) {
        if (!(client.screen instanceof RingWorldEditorScreen editor)) {
            fail(client, "the new sky page was not retained"); return;
        }
        capture(client, "creation-ui-23-new-sky", () -> {
            editor.ringworld$automationTab("PREVIEW"); armAndAdvance();
        });
    }

    private boolean newPreviewSeedRequested;
    private boolean newPreviewUseRequested;
    private boolean newPreviewReadyObserved;
    private void captureNewPreview(Minecraft client) {
        if (!(client.screen instanceof RingSeedPreviewScreen preview)) {
            fail(client, "the new preview tab did not open"); return;
        }
        if (!newPreviewSeedRequested) {
            preview.ringworld$automationSetSeed("24680");
            newPreviewSeedRequested = true; arm(); return;
        }
        if (!preview.ringworld$automationReady()) return;
        if (!newPreviewUseRequested) {
            if (!preview.ringworld$automationAppliedSeedIs("67890")
                    || !preview.ringworld$automationVanillaSeedIs("67890")) {
                fail(client, "typing a preview seed changed the applied or vanilla seed before Use");
                return;
            }
            preview.ringworld$automationUseSeed();
            newPreviewUseRequested = true;
            arm(); return;
        }
        if (!preview.ringworld$automationAppliedSeedIs("24680")
                || !preview.ringworld$automationVanillaSeedIs("67890")) {
            fail(client, "Use did not lock the preview seed for Apply"); return;
        }
        if (!newPreviewReadyObserved) { newPreviewReadyObserved = true; arm(); return; }
        capture(client, "creation-ui-24-new-preview", () -> {
            preview.ringworld$automationDone();
            if (!(client.screen instanceof RingWorldEditorScreen editor)
                    || !editor.ringworld$automationDraftSeedIs("24680")
                    || !editor.ringworld$automationSelectedSeedIs("24680")
                    || !editor.ringworld$automationParentSeedIs("67890")
                    || !(client.screen instanceof RingWorldEditorScreen)) {
                fail(client, "new preview seed did not return as a draft"); return;
            }
            resizeFramebuffer(client, NARROW_FRAMEBUFFER_WIDTH, MINIMUM_FRAMEBUFFER_HEIGHT);
            editor.ringworld$automationTab("WALLS");
            armAndAdvance();
        });
    }

    private void captureNewCompactWalls(Minecraft client) {
        if (!(client.screen instanceof RingWorldEditorScreen editor)
                || !hasLogicalSize(client, NARROW_FRAMEBUFFER_WIDTH / 4,
                        MINIMUM_SCALE_FOUR_LOGICAL_HEIGHT)) {
            fail(client, "new Walls page did not fit the 320-wide view"); return;
        }
        capture(client, "creation-ui-25-new-compact-walls", () -> {
            editor.ringworld$automationApply(); armAndAdvance();
        });
    }

    private void verifyNewApplyAndOpenWorldTab(Minecraft client) {
        if (!(client.screen instanceof CreateWorldScreen screen)
                || !(screen instanceof RingWorldCreationScreen.LayoutButtonOwner owner)
                || !"24680".equals(owner.ringworld$seedText())) {
            fail(client, "new Apply did not commit the preview seed and return to Create World");
            return;
        }
        owner.ringworld$openNewEditorForAutomation();
        if (!(client.screen instanceof RingWorldEditorScreen editor)) {
            fail(client, "could not reopen the editor to check seed cancellation");
            return;
        }
        if (editor.ringworld$automationNetherTorus() != expectedTorus
                || RingWorldConfig.load().netherTorus() != expectedTorus) {
            fail(client, "Apply did not preserve the Nether choice"); return;
        }
        editor.ringworld$automationTab("TERRAIN");
        editor.ringworld$automationToggleTorus();
        editor.ringworld$automationTab("RING");
        editor.setDraftSeed("13579");
        editor.useDraftSeed();
        if (!editor.ringworld$automationSelectedSeedIs("13579")
                || !"24680".equals(owner.ringworld$seedText())) {
            fail(client, "Use changed Create World before Apply");
            return;
        }
        editor.onClose();
        if (!(client.screen instanceof ConfirmScreen confirm)) {
            fail(client, "cancel did not ask to discard the changed seed");
            return;
        }
        ((ConfirmScreenAccessor)confirm).ringworld$exitButtons().getFirst()
                .onPress();
        if (client.screen != screen
                || RingWorldConfig.load().netherTorus() != expectedTorus
                || !"24680".equals(owner.ringworld$seedText())) {
            fail(client, "discarding the editor did not restore the original Create World seed");
            return;
        }
        if (!owner.ringworld$hasAppliedPreviewSeed()) {
            fail(client, "the applied preview seed lost its vanilla World tab source marker");
            return;
        }
        boolean selected = false;
        for (var child : screen.children()) {
            if (child instanceof TabNavigationBar tabs) {
                tabs.selectTab(1, false);
                selected = true;
                break;
            }
        }
        if (!selected) {
            fail(client, "vanilla Create World had no World tab navigation");
            return;
        }
        armAndAdvance();
    }

    private void captureVanillaSeedApplied(Minecraft client) {
        if (!(client.screen instanceof CreateWorldScreen screen)
                || !(screen instanceof RingWorldCreationScreen.LayoutButtonOwner owner)
                || !owner.ringworld$hasAppliedPreviewSeed()
                || !"24680".equals(owner.ringworld$seedText())) {
            fail(client, "vanilla World tab lost the applied RingWorld preview seed");
            return;
        }
        capture(client, "creation-ui-26-vanilla-seed-applied");
    }

    private void capture(Minecraft client, String name) {
        capture(client, name, () -> { });
    }

    private void capture(Minecraft client, String name, Runnable afterCapture) {
        capturePending = true;
        Screenshot.grab(client.gameDirectory, name + ".png", client.getMainRenderTarget(), 1, message -> {
            // Screenshot writes on Minecraft's I/O pool. Keep fixture state
            // and the shutdown path on the client thread.
            client.execute(() -> {
                capturesSaved++;
                capturePending = false;
                RingWorldMod.LOGGER.info("[creation-ui-test] screenshot {}", message.getString());
                if (capturesSaved == CAPTURE_COUNT) {
                    RingWorldMod.LOGGER.info("[creation-ui-test] PASS: 26 menu-only captures across GUI scales 1-4 "
                            + "and a 320-wide compact view; two distinct centered-seam seed previews, "
                            + "edit cancellation/texture teardown, rim controls, independent sky/sun selection, "
                            + "Small/Medium/Large maths, and the confirmed 4096x640x192 monument layout "
                            + "refreshed the footer without creating a world.");
                    activeFixture = null;
                    client.stop();
                } else {
                    afterCapture.run();
                }
            });
        });
    }

    private void setGuiScale(Minecraft client, int scale) {
        client.options.guiScale().set(scale);
        client.resizeDisplay();
    }

    private static void resizeFramebuffer(Minecraft client, int targetWidth, int targetHeight) {
        int framebufferWidth = client.getWindow().getWidth();
        int framebufferHeight = client.getWindow().getHeight();
        int screenWidth = client.getWindow().getScreenWidth();
        int screenHeight = client.getWindow().getScreenHeight();
        double pixelRatioX = screenWidth > 0 ? (double) framebufferWidth / screenWidth : 1.0;
        double pixelRatioY = screenHeight > 0 ? (double) framebufferHeight / screenHeight : 1.0;
        client.getWindow().setWindowed(
                Math.max(1, (int) Math.round(targetWidth / pixelRatioX)),
                Math.max(1, (int) Math.round(targetHeight / pixelRatioY)));
    }

    private static boolean hasRequiredFramebuffer(Minecraft client) {
        return client.getWindow().getWidth() == REQUIRED_FRAMEBUFFER_WIDTH
                && client.getWindow().getHeight() >= MINIMUM_FRAMEBUFFER_HEIGHT;
    }

    private static boolean hasLogicalSize(Minecraft client, int width, int minimumHeight) {
        return client.getWindow().getGuiScaledWidth() == width
                && client.getWindow().getGuiScaledHeight() >= minimumHeight;
    }

    private RingWorldCreationScreen creationScreen(Minecraft client) {
        return client.screen instanceof RingWorldCreationScreen screen ? screen : null;
    }

    private void arm() {
        readyAfterFrame = renderedFrames + SETTLE_FRAMES;
    }

    private void armAndAdvance() {
        arm();
        stage++;
    }

    private static boolean hasMetric(RingWorldCreationScreen screen, String expected) {
        return screen.ringworld$automationMetricLines().contains(expected);
    }

    private boolean settled() {
        return renderedFrames >= readyAfterFrame;
    }

    private boolean fail(Minecraft client, String reason) {
        RingWorldMod.LOGGER.error("[creation-ui-test] FAIL: {}", reason);
        finished = true;
        activeFixture = null;
        client.stop();
        return true;
    }
}
