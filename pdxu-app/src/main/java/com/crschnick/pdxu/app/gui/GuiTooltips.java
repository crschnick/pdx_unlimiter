package com.crschnick.pdxu.app.gui;

import com.crschnick.pdxu.app.comp.base.TooltipHelper;
import com.crschnick.pdxu.app.platform.AccessibilityHelper;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.scene.Node;
import javafx.scene.control.Tooltip;
import javafx.util.Duration;

public class GuiTooltips {

    public static void install(Node node, String text) {
        if (text == null) {
            return;
        }

        Platform.runLater(() -> {
            var tt = TooltipHelper.create(new ReadOnlyStringWrapper(text), null);
            tt.setShowDelay(Duration.millis(350));
            tt.setShowDuration(Duration.INDEFINITE);
            Tooltip.install(node, tt);
            // Tooltips are not announced by screen readers
            if (AccessibilityHelper.isIconButton(node) && node.getAccessibleText() == null) {
                node.setAccessibleText(text);
            }
        });
    }
}
