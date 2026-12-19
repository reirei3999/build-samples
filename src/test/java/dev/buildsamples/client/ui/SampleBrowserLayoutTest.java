package dev.buildsamples.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.buildsamples.client.ui.SampleBrowserScreen.BrowsePanelLayout;
import dev.buildsamples.client.ui.SampleBrowserScreen.CapturePanelLayout;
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
}
