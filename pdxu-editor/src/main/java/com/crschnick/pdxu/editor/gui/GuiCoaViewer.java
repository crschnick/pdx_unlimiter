package com.crschnick.pdxu.editor.gui;

import com.crschnick.pdxu.app.core.AppI18n;
import com.crschnick.pdxu.app.core.window.AppModifiedStage;
import com.crschnick.pdxu.app.core.window.AppWindowStyle;
import com.crschnick.pdxu.app.util.Hyperlinks;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Stage;

import org.kordamp.ikonli.javafx.FontIcon;

public class GuiCoaViewer<T extends GuiCoaDisplayType> {

    private final GuiCoaViewerState<T> state;

    public GuiCoaViewer(GuiCoaViewerState<T> state) {
        this.state = state;
    }

    public void createStage() {
        Stage stage = new Stage();
        stage.titleProperty()
                .bind(AppI18n.observable(
                        "coaPreview", state.editorNode.getKeyName().orElse("?")));
        var scene = new Scene(createLayout(), 800, 600);
        scene.setFill(Color.TRANSPARENT);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F5), () -> state.refresh());
        stage.setScene(scene);

        AppModifiedStage.prepareStage(stage);
        AppWindowStyle.addIcons(stage);
        AppWindowStyle.addStylesheets(scene);
        AppWindowStyle.addNavigationPseudoClasses(scene);

        stage.show();
    }

    private Region createLayout() {
        BorderPane layout = new BorderPane();
        layout.getStyleClass().add("editor");
        var v = new VBox();
        v.setFillWidth(true);
        v.setPadding(new Insets(20, 20, 20, 20));
        v.getStyleClass().add("editor-nav-bar-container");
        var topBars = new VBox(v);
        topBars.setFillWidth(true);
        layout.setTop(topBars);

        // Disable focus on startup
        layout.requestFocus();

        HBox topBar = new HBox();
        topBar.setAlignment(Pos.CENTER);
        topBar.setFillHeight(true);
        topBar.getStyleClass().add("coa-options");
        topBar.setSpacing(5);

        Button coaHelp = new Button();
        coaHelp.setOnAction(e -> {
            Hyperlinks.open(state.getDocumentation());
            e.consume();
        });
        coaHelp.setGraphic(new FontIcon("mdi-help-circle-outline"));
        coaHelp.setAccessibleText("Help");
        topBar.getChildren().add(coaHelp);

        Button refresh = new Button();
        refresh.setOnAction(e -> {
            state.refresh();
            e.consume();
        });
        refresh.setGraphic(new FontIcon("mdi-refresh"));
        refresh.setAccessibleText("Refresh");
        topBar.getChildren().add(refresh);

        var spacer = new Region();
        spacer.setMinWidth(20);
        topBar.getChildren().add(spacer);

        HBox coaOptionsBar = new HBox();
        coaOptionsBar.setSpacing(10);
        state.init(coaOptionsBar);
        topBar.getChildren().add(coaOptionsBar);

        layout.setTop(topBar);

        layout.setCenter(new ImageView(state.getImage()));
        state.imageProperty().addListener((c, o, n) -> {
            layout.setCenter(new ImageView(n));
        });

        return layout;
    }
}
