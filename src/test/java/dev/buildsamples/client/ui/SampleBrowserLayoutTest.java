package dev.buildsamples.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.buildsamples.client.ui.SampleBrowserScreen.BrowsePanelLayout;
import dev.buildsamples.client.ui.SampleBrowserScreen.CapturePanelLayout;
import dev.buildsamples.client.ui.SampleBrowserScreen.PreviewPanelLayout;
import org.junit.jupiter.api.Test;

class SampleBrowserLayoutTest {
    @Test
    void compact427By240LayoutReservesInspectorSpaceForRolePickers() {
        int inspectorStart = 34;
        int gridStart = 97;
        int buttonHeight = 18;
        var layout = BrowsePanelLayout.fit(240, 8, inspectorStart, gridStart, buttonHeight, true);
        assertEquals(inspectorStart, layout.inspectorY());
        assertEquals(gridStart + layout.gridHeight() + 4, layout.selectionToolbarY());
        assertEquals(232, layout.selectionToolbarY() + buttonHeight);
    }

    @Test
    void compactPreviewAndGridFitAboveTheSelectionToolbar() {
        var layout = PreviewPanelLayout.fit(8, 97, 220, 113);
        assertEquals(8, layout.viewport().left() - 1);
        assertTrue(layout.viewport().height() > 0);
        assertTrue(layout.viewport().bottom() < layout.panel().bottom());
        assertTrue(layout.panel().bottom() < layout.cards().top());
        assertEquals(210, layout.cards().bottom());
    }

    @Test
    void widePreviewIsBesideTheGridAndStaysInTheExistingBrowseColumn() {
        var layout = PreviewPanelLayout.fit(12, 110, 400, 200);
        assertTrue(layout.cards().right() < layout.panel().left());
        assertEquals(layout.cards().top(), layout.panel().top());
        assertEquals(layout.cards().bottom(), layout.panel().bottom());
        assertEquals(412, layout.panel().right());
    }

    @Test
    void captureRegistrationAndErrorsStayVisibleAtShortGuiHeights() {
        for (int height : new int[] {160, 180}) {
            int availableHeight = height - 34 - 8;
            var layout = CapturePanelLayout.fit(availableHeight);
            assertTrue(layout.compact());
            assertEquals(layout.idY(), layout.categoryY());
            assertTrue(layout.axisY() + layout.buttonHeight() < layout.idLabelY());
            assertTrue(layout.idY() + layout.buttonHeight() < layout.submitY());
            assertTrue(layout.submitY() + layout.submitHeight() < layout.errorY());
            assertTrue(layout.errorY() + 9 <= layout.panelHeight());
            assertTrue(layout.panelHeight() <= availableHeight);
        }
    }

    @Test
    void restoredScrollClampsToTheCurrentGridBounds() {
        assertEquals(50, SampleBrowserScreen.clampScrollOffset(50, 12, 2, 100));
        assertEquals(175, SampleBrowserScreen.clampScrollOffset(500, 12, 2, 100));
        assertEquals(0, SampleBrowserScreen.clampScrollOffset(-10, 12, 2, 100));
        assertEquals(0, SampleBrowserScreen.clampScrollOffset(50, 0, 2, 100));
    }
}
