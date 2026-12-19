package dev.buildsamples.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.buildsamples.client.ui.SampleBrowserScreen.BrowsePanelLayout;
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
}
