package com.crschnick.pdxu.app.comp.base;

import com.crschnick.pdxu.app.comp.Comp;
import com.crschnick.pdxu.app.comp.CompStructure;
import com.crschnick.pdxu.app.comp.SimpleCompStructure;
import com.crschnick.pdxu.app.platform.LabelGraphic;
import com.crschnick.pdxu.app.platform.Listeners;
import com.crschnick.pdxu.app.platform.PlatformThread;

import javafx.beans.property.Property;
import javafx.beans.value.ObservableValue;
import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

import atlantafx.base.controls.ToggleSwitch;
import lombok.EqualsAndHashCode;
import lombok.Value;

@Value
@EqualsAndHashCode(callSuper = true)
public class ToggleSwitchComp extends Comp<CompStructure<ToggleSwitch>> {

    Property<Boolean> selected;
    ObservableValue<String> name;
    ObservableValue<LabelGraphic> graphic;

    @Override
    public CompStructure<ToggleSwitch> createBase() {
        var s = new ToggleSwitch();
        s.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.SPACE || event.getCode() == KeyCode.ENTER) {
                s.setSelected(!s.isSelected());
                event.consume();
            }
        });
        s.setAlignment(Pos.CENTER);
        s.getStyleClass().add("toggle-switch-comp");
        s.setSelected(selected.getValue() != null ? selected.getValue() : false);
        s.selectedProperty().addListener((observable, oldValue, newValue) -> {
            selected.setValue(newValue);
        });
        Listeners.attachWithScene(s, selected, newValue -> {
            PlatformThread.runLaterIfNeeded(() -> {
                s.setSelected(newValue != null ? newValue : false);
            });
        });
        if (name != null) {
            Listeners.subscribeWithScene(s, name, value -> {
                PlatformThread.runLaterIfNeeded(() -> {
                    s.setText(value);
                    // The skin does not report the text by itself
                    s.setAccessibleText(value);
                });
            });
        }
        if (graphic != null) {
            Listeners.subscribeWithScene(s, graphic, value -> {
                PlatformThread.runLaterIfNeeded(() -> {
                    s.setGraphic(value != null ? value.createGraphicNode() : null);
                });
            });
            s.pseudoClassStateChanged(PseudoClass.getPseudoClass("has-graphic"), true);
        }
        return new SimpleCompStructure<>(s);
    }
}
