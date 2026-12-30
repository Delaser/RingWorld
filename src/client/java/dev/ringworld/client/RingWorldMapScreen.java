package dev.ringworld.client;

import dev.ringworld.RingWorldBuildIdentity;
import dev.ringworld.world.AtlasPregenerationAction;
import dev.ringworld.world.AtlasPregenerationStatus;
import dev.ringworld.world.AtlasPregenerationView;
import dev.ringworld.world.RingLodQuality;
import dev.ringworld.world.RingTerrainNoiseMapping;
import dev.ringworld.world.RingTerrainPreviewHud;
import dev.ringworld.world.RingWorldMapLayout;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Non-pausing generation progress, shared world policy and local display controls. */
public final class RingWorldMapScreen extends RingGuiScreen {
    private enum Page { GENERATION, WORLD, DISPLAY }
    private Page page = Page.GENERATION;
    private boolean showDetails;
    private RingWorldMapLayout layout;
    private AtlasPregenerationStatus buttonStatus;
    private AtlasPregenerationStatus displayed;
    private AtlasPregenerationView formatted;
    private boolean outsideBuilding;
    private boolean canBuild;
    private int retryTicks;

    public RingWorldMapScreen(Screen parent) {
        super(Component.literal("RingWorld"));
    }

    public static boolean canOpen() {
        return ClientRingState.geometry() != null && AtlasPregenerationClientState.canRequestCurrent();
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        layout = new RingWorldMapLayout(width, height);
        AtlasPregenerationClientState.requestCurrent();
        retryTicks = 20;
        rebuild();
    }

    @Override
    public void tick() {
        AtlasPregenerationStatus status = AtlasPregenerationClientState.status().orElse(null);
        // Control replies and progress updates already carry an authoritative snapshot.
        // Retry only when the initial snapshot has not arrived.
        if (status == null && --retryTicks <= 0) {
            AtlasPregenerationClientState.requestCurrent();
            retryTicks = 20;
        }
        if (!AtlasPregenerationView.sameControls(buttonStatus, status)
                || outsideBuilding != ClientRingState.outsideBuilding()
                || canBuild != ClientRingState.canControlBuilding()) rebuild();
    }

    private AtlasPregenerationView view(AtlasPregenerationStatus status) {
        if (status != displayed) {
            formatted = AtlasPregenerationView.from(status);
            displayed = status;
        }
        return formatted;
    }

    private void rebuild() {
        clearWidgets();
        buttonStatus = AtlasPregenerationClientState.status().orElse(null);
        outsideBuilding = ClientRingState.outsideBuilding();
        canBuild = ClientRingState.canControlBuilding();
        int panel = layout.panel(), left = layout.left();
        int third = (panel - 12) / 3;
        addRenderableWidget(Button.builder(Component.literal("Generation"
                        + (page == Page.GENERATION ? " *" : "")), button -> {
                    page = Page.GENERATION; rebuild();
                }).bounds(left, 36, third, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Display"
                        + (page == Page.DISPLAY ? " *" : "")), button -> {
                    page = Page.DISPLAY; rebuild();
                }).bounds(left + panel - third, 36, third, 20).build());
        addRenderableWidget(Button.builder(Component.literal("World"
                        + (page == Page.WORLD ? " *" : "")), button -> {
                    page = Page.WORLD; rebuild();
                }).bounds(left + third + 6, 36, panel - 2 * (third + 6), 20).build());
        if (page == Page.WORLD) {
            Button building = Button.builder(Component.literal("Outside building: "
                    + (ClientRingState.outsideBuilding() ? "On" : "Off")), button -> {
                RingClientPayloadTransport.send(new dev.ringworld.net.RingBuildingControlPayload(
                        ClientRingState.layoutFingerprint(), !ClientRingState.outsideBuilding()));
            }).bounds(left, 94, panel, 20).build();
            building.active = ClientRingState.canControlBuilding();
            addRenderableWidget(building);
        } else if (page == Page.DISPLAY) {
            RingLodQuality[] levels = RingLodQuality.values();
            int gap = 4, each = (panel - gap * (levels.length - 1)) / levels.length;
            for (int i = 0; i < levels.length; i++) {
                RingLodQuality level = levels[i];
                addRenderableWidget(Button.builder(Component.literal(level.label()
                                + (RingClientLodTuning.quality() == level ? " *" : "")), button -> {
                            RingClientLodTuning.select(level); rebuild();
                        }).bounds(left + i * (each + gap), 85,
                                i == levels.length - 1 ? panel - i * (each + gap) : each, 20).build());
            }
            addRenderableWidget(Button.builder(Component.literal("Nearby block correction: "
                            + (RingDistortionTuning.enabled() ? "On" : "Off")), button -> {
                        RingDistortionTuning.select(!RingDistortionTuning.enabled()); rebuild();
                    }).bounds(left, layout.correctionY(), panel, 20).build());
            addRenderableWidget(Button.builder(Component.literal("Correction distance: "
                            + RingDistortionTuning.chunks() + " chunks each way"), button -> {
                        RingDistortionTuning.distance(RingDistortionTuning.chunks() % 8 + 1); rebuild();
                    }).bounds(left, layout.distanceY(), panel, 20).build());
            int half = (panel - gap) / 2;
            addRenderableWidget(Button.builder(Component.literal(
                            showDetails ? "Hide details" : "Detail information"),
                    button -> { showDetails = !showDetails; rebuild(); })
                    .bounds(left, layout.detailButtonY(), half, 20).build());
            var fade = Button.builder(Component.literal("Sky fade: "
                            + (RingAtmosphereTuning.enabled() ? "On" : "Off")), button -> {
                        RingAtmosphereTuning.select(!RingAtmosphereTuning.enabled()); rebuild();
                    }).bounds(left + half + gap, layout.detailButtonY(), panel - half - gap, 20).build();
            fade.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                    "Fade the Atmosphere sky to stars at altitude or when looking out over a wall. This session only.")));
            addRenderableWidget(fade);
        } else {
            AtlasPregenerationStatus status = buttonStatus;
            if (status != null && !(showDetails && layout.compactTechnical())) {
                var actions = view(status).actions();
                int y = RingWorldMapLayout.ACTION_Y;
                if (actions.contains(AtlasPregenerationAction.START)) {
                    addRenderableWidget(Button.builder(Component.literal(status.progress().state().isTerminal()
                                    ? "Retry Generate Entire Ring" : "Generate Entire Ring"),
                            button -> confirmStart(status)).bounds(left, y, panel, 20).build());
                }
                if (actions.contains(AtlasPregenerationAction.PAUSE)) {
                    addRenderableWidget(controlButton("Pause", AtlasPregenerationAction.PAUSE,
                            status, left, y, layout.actionWidth()));
                }
                if (actions.contains(AtlasPregenerationAction.RESUME)) {
                    addRenderableWidget(controlButton("Resume", AtlasPregenerationAction.RESUME,
                            status, left, y, layout.actionWidth()));
                }
                if (actions.contains(AtlasPregenerationAction.CANCEL)) {
                    addRenderableWidget(Button.builder(Component.literal("Stop generation..."),
                            button -> confirmStop(status)).bounds(layout.stopX(), layout.stopY(),
                            layout.actionWidth(), 20).build());
                }
            }
            addRenderableWidget(Button.builder(Component.literal(
                            showDetails ? "Hide technical details" : "Technical details"),
                    button -> { showDetails = !showDetails; rebuild(); })
                    .bounds(left, layout.technicalY(), panel, 20).build());
        }
        addRenderableWidget(Button.builder(Component.literal("Return to game"), button -> onClose())
                .bounds(width / 2 - 85, layout.returnY(), 170, 20).build());
    }

    private Button controlButton(String label, AtlasPregenerationAction action,
                                 AtlasPregenerationStatus status, int x, int y, int w) {
        return Button.builder(Component.literal(label),
                button -> AtlasPregenerationClientState.control(status.worldHash(), action))
                .bounds(x, y, w, 20).build();
    }

    private void confirmStart(AtlasPregenerationStatus status) {
        RingMinecraftClientAccess.setScreen(minecraft, new ConfirmScreen(confirmed -> {
            if (confirmed) AtlasPregenerationClientState.control(status.worldHash(), AtlasPregenerationAction.START);
            RingMinecraftClientAccess.setScreen(minecraft, this);
        }, Component.literal("Generate Entire Ring?"),
                Component.literal("This generates and saves %,d canonical terrain chunks. "
                        .formatted(status.canonicalChunks())
                        + "It can take time and create real region files on disk."),
                Component.literal("Generate"), Component.literal("Back")));
    }

    private void confirmStop(AtlasPregenerationStatus status) {
        RingMinecraftClientAccess.setScreen(minecraft, new ConfirmScreen(confirmed -> {
            if (confirmed) AtlasPregenerationClientState.control(status.worldHash(), AtlasPregenerationAction.CANCEL);
            RingMinecraftClientAccess.setScreen(minecraft, this);
        }, Component.literal("Stop generation?"),
                Component.literal("Already generated chunks remain saved."),
                Component.literal("Stop"), Component.literal("Back")));
    }

    void openDisplayForAutomation() { page = Page.DISPLAY; rebuild(); }
    void openGenerationForAutomation() { page = Page.GENERATION; rebuild(); }
    void toggleTechnicalForAutomation() { showDetails = !showDetails; rebuild(); }

    void cycleDetailForAutomation() {
        RingClientLodTuning.select(RingClientLodTuning.quality().next());
        if (page == Page.DISPLAY) rebuild();
    }
    void openStartConfirmationForAutomation() {
        AtlasPregenerationClientState.status().ifPresent(this::confirmStart);
    }
    String buildLabelForAutomation() { return RingWorldBuildIdentity.displayLabel(); }
    String worldgenLabelForAutomation() {
        int mapping = ClientRingState.terrainNoiseMapping();
        return "Worldgen: " + RingTerrainNoiseMapping.diagnosticName(mapping) + " (" + mapping + ")";
    }

    @Override
    public void onClose() { RingMinecraftClientAccess.setScreen(minecraft, null); }

    private void backdrop(GuiGraphicsExtractor g, int top, int bottom) {
        g.fill(layout.left(), top, layout.left() + layout.panel(), bottom, 0xA0101C21);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        int center = width / 2, left = layout.left() + 6;
        g.centeredText(font, title, center, 11, 0xFFFFFFFF);
        if (page == Page.WORLD) {
            backdrop(g, 62, 86);
            backdrop(g, 119, canBuild ? 154 : 178);
            g.text(font, Component.literal("Building beyond the side walls"), left, 69, 0xFFE5ECE5);
            g.text(font, Component.literal("Shared by everyone in this world."), left, 126, 0xFFB4C4BA);
            g.text(font, Component.literal("Turning off keeps existing builds."), left, 139, 0xFFB4C4BA);
            if (!canBuild)
                g.text(font, Component.literal("Only the owner or a gamemaster can change this."),
                        left, 163, 0xFFFFD060);
            return;
        }
        if (page == Page.DISPLAY) {
            backdrop(g, 62, 80);
            g.text(font, Component.literal("Distant terrain detail"), left, 67, 0xFFE5ECE5);
            backdrop(g, 109, 138);
            if (!showDetails || !layout.compactDisplay()) {
                g.text(font, Component.literal("Applies to this player immediately."), left, 113, 0xFFB4C4BA);
                g.text(font, Component.literal("Other players can choose differently."), left, 125, 0xFFB4C4BA);
            }
            if (showDetails) {
                int y = layout.detailTextY();
                if (!layout.compactDisplay()) backdrop(g, y - 4, y + 25);
                g.text(font, Component.literal("Low samples every 8 blocks, Medium every 2."),
                        left, y, 0xFFB4C4BA);
                g.text(font, Component.literal("High uses every block in the source Atlas."),
                        left, y + 12, 0xFFB4C4BA);
            }
            return;
        }
        AtlasPregenerationStatus status = AtlasPregenerationClientState.status().orElse(null);
        if (status == null) {
            backdrop(g, 69, 100);
            g.centeredText(font, Component.literal("Requesting generation status..."),
                    center, 80, 0xFFD0D0D0);
            return;
        }
        AtlasPregenerationView view = view(status);
        if (!(showDetails && layout.compactTechnical())) {
            backdrop(g, 61, 143);
            g.text(font, Component.literal("Entire-ring generation · " + view.dimensions()),
                    left, 67, 0xFFE5ECE5);
            g.text(font, Component.literal(view.state() + " · " + view.chunks()),
                    left, 81, 0xFFA6CC91);
            int barWidth = layout.panel() - 12;
            g.fill(left, 97, left + barWidth, 105, 0xFF253638);
            long total = status.progress().totalCells();
            int done = total == 0 ? barWidth : (int)(barWidth * Math.min(total,
                    status.progress().presentCells()) / total);
            g.fill(left, 97, left + done, 105, 0xFFA6CC91);
            g.text(font, Component.literal("ETA: " + view.eta()), left, 114, 0xFFB4C4BA);
            if (!status.canControl()) {
                g.text(font, Component.literal("Read-only: ask the owner or gamemaster."),
                        left, 128, 0xFFFFD060);
            } else if (!view.error().isEmpty()) {
                String error = view.error();
                if (font.width(error) > barWidth) {
                    if (mouseX >= left && mouseX < left + barWidth && mouseY >= 126 && mouseY < 140) {
                        g.setTooltipForNextFrame(font.split(Component.literal(error), Math.max(100, width / 2 - 20)),
                                mouseX, mouseY);
                    }
                    error = font.plainSubstrByWidth(error, barWidth - font.width("…")) + "…";
                }
                g.text(font, Component.literal(error), left, 128, 0xFFFF9080);
            } else {
                g.text(font, Component.literal("Generated chunks remain saved."),
                        left, 128, 0xFFB4C4BA);
            }
        }
        if (showDetails) {
            var entries = RingTerrainPreviewHud.entries(ClientRingState.terrainPreviewStage());
            int y = layout.previewY() - 60;
            backdrop(g, y - 6, layout.previewY() + layout.previewRows() * 12 + 2);
            g.text(font, Component.literal(worldgenLabelForAutomation()), left, y, 0xFFB4C4BA);
            g.text(font, Component.literal(view.cells()), left, y + 12, 0xFFB4C4BA);
            g.text(font, Component.literal("Elapsed: " + view.elapsed()), left, y + 24, 0xFFB4C4BA);
            g.text(font, Component.literal(view.rate()), left, y + 36, 0xFFB4C4BA);
            g.text(font, Component.literal(RingWorldBuildIdentity.displayLabel()),
                    left, y + 48, 0xFFB4C4BA);
            for (int i = 0; i < entries.size(); i++) {
                var entry = entries.get(i);
                g.text(font, Component.literal(entry.name() + ": " + entry.state().label()),
                        layout.previewX(i), layout.previewLine(i), 0xFFB4C4BA);
            }
        }
    }
}
