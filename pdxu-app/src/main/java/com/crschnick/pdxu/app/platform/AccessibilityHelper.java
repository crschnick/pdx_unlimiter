package com.crschnick.pdxu.app.platform;

import com.crschnick.pdxu.app.prefs.AppPrefs;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ComboBoxBase;
import javafx.scene.control.Control;
import javafx.scene.control.Slider;
import javafx.scene.control.TextInputControl;

import atlantafx.base.controls.ToggleSwitch;

public class AccessibilityHelper {

    public static boolean isReducedMotion() {
        return Platform.getPreferences().isReducedMotion()
                || (AppPrefs.get() != null && AppPrefs.get().performanceMode().get());
    }

    public static boolean isIconButton(Node node) {
        return node instanceof ButtonBase b
                && (b.getText() == null || b.getText().isEmpty());
    }

    // Finds the first control in a comp that has no text of its own, so that has to be named by a label
    public static Control findInput(Node node) {
        if (node instanceof Control c) {
            var input = c instanceof TextInputControl
                    || c instanceof ComboBoxBase<?>
                    || c instanceof Slider
                    || (c instanceof ToggleSwitch t
                            && (t.getText() == null || t.getText().isEmpty()));
            return input ? c : null;
        }

        if (node instanceof Parent p) {
            for (Node child : p.getChildrenUnmodifiable()) {
                var found = findInput(child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
