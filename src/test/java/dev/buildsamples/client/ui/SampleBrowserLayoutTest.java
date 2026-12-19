package dev.buildsamples.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.buildsamples.client.ui.SampleBrowserScreen.BrowseColumnLayout;
import dev.buildsamples.client.ui.SampleBrowserScreen.BrowsePanelLayout;
import dev.buildsamples.client.ui.SampleBrowserScreen.CapturePanelLayout;
import dev.buildsamples.client.ui.SampleBrowserScreen.PreviewPanelLayout;
import dev.buildsamples.client.ui.SampleBrowserScreen.RolePickerPage;
import java.util.List;
import org.junit.jupiter.api.Test;

class SampleBrowserLayoutTest {
    @Test
    void materialSteppersCycleInBothDirectionsThroughDefault() {
        var options = List.of("spruce", "dark_oak", "copper");
        assertEquals("spruce", SampleBrowserScreen.stepOption(options, null, 1));
        assertEquals("dark_oak", SampleBrowserScreen.stepOption(options, "spruce", 1));
        assertNull(SampleBrowserScreen.stepOption(options, "copper", 1));
        assertEquals("copper", SampleBrowserScreen.stepOption(options, null, -1));
        assertEquals("dark_oak", SampleBrowserScreen.stepOption(options, "copper", -1));
        assertNull(SampleBrowserScreen.stepOption(options, "spruce", -1));
        assertEquals("copper", SampleBrowserScreen.stepOption(options, "minecraft:red_wool", -1));
    }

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
    void compactInspectorPagesFitFiveSteppersAndKeepToolRowsReachable() {
        int height = 240;
        int inspectorTop = 34;
        int stepperHeight = 14;
        int buttonHeight = 16;
        int rowStep = buttonHeight + 2;
        int middleTop = inspectorTop + 25;
        int middleBottom = height - 8 - 5 - 18 - 2 - buttonHeight - 3 - buttonHeight - 4;
        int globalHeight = middleBottom - rowStep - middleTop;

        assertTrue(SampleBrowserScreen.needsInspectorPages(globalHeight, rowStep, stepperHeight, true));
        assertTrue(5 * (stepperHeight + 2) <= globalHeight);
        assertTrue(3 * rowStep <= globalHeight);
        assertFalse(SampleBrowserScreen.needsInspectorPages(5 * (stepperHeight + 2) + 3 * rowStep,
                rowStep, stepperHeight, true));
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
    void singleRoleRowSharesSpaceWithPageButtonAndReachesEveryRole() {
        for (int page = 0; page < 4; page++) {
            assertEquals(new RolePickerPage(page, 4, page, page + 1, true),
                    RolePickerPage.fit(4, 1, page));
        }
        assertEquals(RolePickerPage.fit(4, 1, 0), RolePickerPage.fit(4, 1, 4));
        assertEquals(new RolePickerPage(1, 2, 2, 4, false), RolePickerPage.fit(4, 3, 1));
        assertEquals(new RolePickerPage(0, 1, 0, 4, false), RolePickerPage.fit(4, 4, 0));
    }

    @Test
    void wideInspectorPairsBulkControlsWhenRolePickerNeedsTheNextRow() {
        int firstBulkY = 152;
        int buttonHeight = 18;
        int rowStep = 20;
        for (int height = 290; height <= 292; height++) {
            int maxMiddleY = height - 82;
            int bulkHeight = maxMiddleY - rowStep - firstBulkY;
            int bulkRows = SampleBrowserScreen.bulkMaterialRows(false, bulkHeight, buttonHeight, rowStep);
            assertEquals(height < 292 ? 1 : 2, bulkRows);
            assertEquals(1, 1 + (maxMiddleY - firstBulkY - bulkRows * rowStep - buttonHeight) / rowStep);
        }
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

    @Test
    void typicalGuiScalesGiveTheSampleListMostOfTheBrowseColumn() {
        int margin = 12;
        for (int width : new int[] {640, 960}) {
            var columns = BrowseColumnLayout.fit(width, margin, false);
            var layout = PreviewPanelLayout.fit(margin, 110, columns.browseWidth(), 230);
            assertTrue(layout.cards().width() >= columns.browseWidth() * 3 / 5);
            assertTrue(layout.panel().width() >= 140);
            assertTrue(layout.panel().right() < columns.inspectorX());
            assertTrue(columns.inspectorWidth() >= 148);
            assertEquals(width - margin, columns.inspectorX() + columns.inspectorWidth());
        }
    }

    @Test
    void compactGuiKeepsTheFullBrowseWidthForCardsAndPreview() {
        int width = 427;
        int margin = 8;
        int gridY = 119;
        int toolbarHeight = 18;
        var columns = BrowseColumnLayout.fit(width, margin, true);
        var panels = BrowsePanelLayout.fit(240, margin, 34, gridY, toolbarHeight, true);
        var layout = PreviewPanelLayout.fit(margin, gridY, columns.browseWidth(), panels.gridHeight());
        assertTrue(layout.cards().width() >= 250);
        assertEquals(columns.browseWidth(), layout.cards().width());
        assertEquals(layout.cards().width(), layout.panel().width());
        assertTrue(layout.viewport().height() > 0);
        assertTrue(layout.panel().bottom() < layout.cards().top());
        assertTrue(layout.cards().bottom() < panels.selectionToolbarY());
        assertEquals(240 - margin, panels.selectionToolbarY() + toolbarHeight);
        assertEquals(width - margin, columns.inspectorX() + columns.inspectorWidth());
    }
}
