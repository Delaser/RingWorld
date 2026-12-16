package dev.ringworld.world;

import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure coverage for status invariants, UI actions, and permission policy. */
class AtlasPregenerationUiModelTest {
    @Test
    void stateAwareActionsAndDurableChunkCountArePresented() {
        AtlasPregenerationStatus running = status(AtlasPregenerationState.RUNNING, 7, true);
        AtlasPregenerationView view = AtlasPregenerationView.from(running);

        assertEquals("7 / 16 canonical chunks", view.chunks());
        assertTrue(view.actions().contains(AtlasPregenerationAction.PAUSE));
        assertTrue(view.actions().contains(AtlasPregenerationAction.CANCEL));
        assertFalse(view.actions().contains(AtlasPregenerationAction.START));

        AtlasPregenerationView complete = AtlasPregenerationView.from(status(AtlasPregenerationState.COMPLETE, 16, true));
        assertTrue(complete.actions().isEmpty());
        AtlasPregenerationView readonly = AtlasPregenerationView.from(status(AtlasPregenerationState.IDLE, 0, false));
        assertTrue(readonly.actions().isEmpty());
    }

    @Test
    void statusRejectsMismatchedTotalsAndPermissionPolicyIsExplicit() {
        assertThrows(IllegalArgumentException.class, () -> new AtlasPregenerationStatus(1L, 1024, 256,
                5, 8, 16, 3, new AtlasPregenerationProgress(AtlasPregenerationState.RUNNING,
                1, 15, 4, 64, 1.0, Duration.ofSeconds(1), Optional.empty(), Optional.empty()), true, Optional.empty()));
        assertTrue(AtlasPregenerationAccess.canControl(true, false));
        assertTrue(AtlasPregenerationAccess.canControl(false, true));
        assertFalse(AtlasPregenerationAccess.canControl(false, false));
    }

    @Test
    void controlsOnlyRebuildForChangesToTheirMeaning() {
        var running = status(AtlasPregenerationState.RUNNING, 7, true);
        assertTrue(AtlasPregenerationView.sameControls(null, null));
        assertFalse(AtlasPregenerationView.sameControls(null, running));
        assertFalse(AtlasPregenerationView.sameControls(running, null));
        assertTrue(AtlasPregenerationView.sameControls(running, status(AtlasPregenerationState.RUNNING, 8, true)));
        assertFalse(AtlasPregenerationView.sameControls(running, status(AtlasPregenerationState.RUNNING, 7, false)));
        assertFalse(AtlasPregenerationView.sameControls(running, status(AtlasPregenerationState.PAUSED, 7, true)));
        assertFalse(AtlasPregenerationView.sameControls(status(AtlasPregenerationState.IDLE, 7, true),
                status(AtlasPregenerationState.CANCELLED, 7, true)));
        assertFalse(AtlasPregenerationView.sameControls(running, new AtlasPregenerationStatus(
                0xBEEF, 1024, 256, 5, 8, 16, 7, running.progress(), true, Optional.empty())));
    }

    @Test
    void mapFitsEveryScaledHeightBetweenMinimumAndFullHd() {
        int stages = RingTerrainPreviewStage.values().length;
        for (int height = 240; height <= 1080; height++) {
            for (int width : new int[]{320, 321, 374, 375, 640, 1920}) {
                var layout = new RingWorldMapLayout(width, height);
                assertTrue(layout.left() >= 8);
                assertTrue(layout.left() + layout.panel() <= width - 8);
                assertTrue(layout.actionWidth() >= 148);
                assertTrue(layout.stopX() >= layout.left() + layout.actionWidth() + 4
                        || layout.stopY() >= RingWorldMapLayout.ACTION_Y + 24);
                assertTrue(layout.stopX() + layout.actionWidth() <= layout.left() + layout.panel());
                assertTrue(layout.stopY() + 24 <= layout.technicalY());
                assertTrue(layout.technicalY() + 24 <= layout.returnY());
                assertTrue(layout.returnY() + 20 < height);
                assertTrue(layout.previewY() - 66 >= (layout.compactTechnical() ? 60 : layout.stopY() + 24));
                assertTrue(layout.previewY() + layout.previewRows() * 12 + 2 <= layout.technicalY() - 4);
                for (int i = 0; i < stages; i++) {
                    assertTrue(layout.previewX(i) + 136 <= layout.left() + layout.panel());
                    assertTrue(layout.previewLine(i) + 10 <= layout.previewY() + layout.previewRows() * 12);
                    if (i > 0) assertTrue(layout.previewLine(i) > layout.previewLine(i - 1)
                            || layout.previewX(i) >= layout.previewX(i - 1) + 136);
                }
                assertTrue(layout.correctionY() >= 141);
                assertTrue(layout.correctionY() + 24 <= layout.distanceY());
                assertTrue(layout.distanceY() + 24 <= layout.detailButtonY());
                assertTrue(layout.detailButtonY() + 24 <= layout.returnY());
                assertTrue(layout.detailTextY() >= 109);
                assertTrue(layout.detailTextY() + 25 <= layout.correctionY()
                        || layout.detailTextY() >= layout.detailButtonY() + 24);
                assertTrue(layout.detailTextY() + 25 <= layout.returnY() - 4);
            }
        }
    }

    @Test
    void wireValuesAreStableAndIndependentOfEnumOrdering() {
        assertEquals(1, AtlasPregenerationAction.START.wireValue());
        assertEquals(4, AtlasPregenerationAction.CANCEL.wireValue());
        assertEquals(5, AtlasPregenerationState.COMPLETE.wireValue());
        assertEquals(AtlasPregenerationAction.RESUME, AtlasPregenerationAction.fromWireValue(3));
        assertEquals(AtlasPregenerationState.PAUSED, AtlasPregenerationState.fromWireValue(3));
    }

    private static AtlasPregenerationStatus status(AtlasPregenerationState state, long completedChunks,
                                                    boolean canControl) {
        return new AtlasPregenerationStatus(0xCAFE, 1024, 256, 5, 8, 16, completedChunks,
                new AtlasPregenerationProgress(state, 7, 16, 32, 64, 3.5,
                        Duration.ofSeconds(9), Optional.of(Duration.ofSeconds(9)), Optional.empty()),
                canControl, Optional.empty());
    }
}
