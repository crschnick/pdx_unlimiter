package com.crschnick.pdxu.app.gui;

import com.crschnick.pdxu.app.comp.SimpleComp;
import com.crschnick.pdxu.app.core.AppFontSizes;
import com.crschnick.pdxu.app.core.AppI18n;
import com.crschnick.pdxu.app.core.SavegameManagerState;
import com.crschnick.pdxu.app.core.window.AppDialog;
import com.crschnick.pdxu.app.gui.game.GameGuiFactory;
import com.crschnick.pdxu.app.info.SavegameInfo;
import com.crschnick.pdxu.app.installation.Game;
import com.crschnick.pdxu.app.installation.GameAppManager;
import com.crschnick.pdxu.app.installation.dist.GameDistLauncher;
import com.crschnick.pdxu.app.platform.BindingsHelper;
import com.crschnick.pdxu.app.platform.Listeners;
import com.crschnick.pdxu.app.savegame.*;
import com.crschnick.pdxu.app.util.Hyperlinks;
import com.crschnick.pdxu.app.util.PdxToolsHelper;

import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;

import lombok.RequiredArgsConstructor;
import org.kordamp.ikonli.javafx.FontIcon;

import java.util.List;

import static com.crschnick.pdxu.app.gui.GuiStyle.*;

@RequiredArgsConstructor
public class GuiStatusBarComp<T, I extends SavegameInfo<T>> extends SimpleComp {

    private enum Status {
        NONE,
        SELECTED,
        BATCH,
        RUNNING
    }

    private final SavegameManagerState<T, I> savegameManagerState;
    private Status status;

    private Region createRunningBar(Game g) {
        BorderPane barPane = new BorderPane();
        barPane.getStyleClass().add(CLASS_STATUS_BAR);
        barPane.getStyleClass().add(CLASS_STATUS_RUNNING);

        Label text = new Label(
                g.getTranslatedFullName() + " (" + AppI18n.get("running") + ")",
                GameGuiFactory.get(g).createIcon());
        text.getStyleClass().add(CLASS_TEXT);
        barPane.setLeft(text);
        BorderPane.setAlignment(text, Pos.CENTER);

        Label latest = new Label();
        latest.setGraphic(new FontIcon("mdi-clipboard-outline"));
        latest.getStyleClass().add(CLASS_TEXT);
        latest.getStyleClass().add(CLASS_SAVEGAME);

        var watcher = SavegameWatcher.ALL.get(g);
        Listeners.subscribeWeak(latest, watcher.savegamesProperty(), (label, n) -> {
            Platform.runLater(() -> {
                var name = watcher.getLatest()
                        .map(FileImportTarget.StandardImportTarget::getName)
                        .orElse(AppI18n.get("none"));
                label.setText(AppI18n.get("latest") + ": " + name);
            });
        });
        barPane.setCenter(latest);

        Button importLatest = new Button(AppI18n.get("import"));
        importLatest.setGraphic(new FontIcon("mdi-import"));
        importLatest.getStyleClass().add(CLASS_IMPORT);
        importLatest.setOnAction(event -> {
            GameAppManager.getInstance().importLatest();
            event.consume();
        });

        Button b = new Button(AppI18n.get("kill"));
        b.setGraphic(new FontIcon("mdi-stop"));
        b.getStyleClass().add(CLASS_KILL);
        b.setOnAction(event -> {
            GameAppManager.getInstance().kill();
            event.consume();
        });

        HBox buttons = new HBox(importLatest);
        buttons.setSpacing(5);
        buttons.getChildren().add(b);

        {
            Button help = new Button();
            help.setGraphic(new FontIcon("mdi-help-circle-outline"));
            help.getStyleClass().add("help-button");
            help.setAccessibleText("Help");
            help.setOnAction(event -> {
                Hyperlinks.open(Hyperlinks.SAVESCUM_GUIDE);
                event.consume();
            });
            buttons.getChildren().add(help);
        }

        buttons.setFillHeight(true);
        buttons.setAlignment(Pos.CENTER);

        barPane.setRight(buttons);
        return barPane;
    }

    private Region createEntryStatusBar(SavegameEntry<T, I> e) {
        BorderPane barPane = new BorderPane();
        barPane.getStyleClass().add(CLASS_STATUS_BAR);

        HBox buttons = new HBox();
        buttons.setSpacing(10);
        buttons.setFillHeight(true);
        buttons.setAlignment(Pos.CENTER);
        barPane.setRight(buttons);

        SavegameContext.withSavegameContext(e, ctx -> {
            if (ctx.getInfo() == null) {
                return;
            }

            Label text = new Label(
                    ctx.getStorage().getEntryName(e), ctx.getGuiFactory().createIcon());
            AppFontSizes.xl(text);
            text.setGraphicTextGap(9);
            text.getStyleClass().add("text");
            barPane.setLeft(text);
            BorderPane.setAlignment(text, Pos.CENTER);

            var externalData = SavegameCompatibility.determineForModsAndDLCs(e);
            var version = SavegameCompatibility.determineForVersion(
                    ctx.getGame(), ctx.getInfo().getData().getVersion());
            if (externalData == SavegameCompatibility.Compatbility.INCOMPATIBLE
                    || version == SavegameCompatibility.Compatbility.INCOMPATIBLE) {
                barPane.getStyleClass().add(CLASS_STATUS_INCOMPATIBLE);
            } else if (externalData == SavegameCompatibility.Compatbility.UNKNOWN
                    || version == SavegameCompatibility.Compatbility.UNKNOWN) {
                barPane.getStyleClass().add("status-compatible-unknown");
            }
            {
                Button export = new Button(AppI18n.get("export"));
                export.setGraphic(new FontIcon("mdi-export"));
                export.getStyleClass().add(CLASS_EXPORT);
                export.setOnAction(event -> {
                    SavegameActions.exportSavegame(e);
                    savegameManagerState.selectEntry(null);

                    event.consume();
                    hide(barPane);
                });
                buttons.getChildren().add(export);
            }

            if (e.getInfo() != null && ctx.getInstallation().getDist().supportsLauncher()) {
                Button launch = new Button(AppI18n.get("startLauncher"));
                launch.setGraphic(new FontIcon("mdi-play-circle-outline"));
                launch.getStyleClass().add("launcher-button");
                launch.setOnAction(event -> {
                    GameDistLauncher.startLauncherWithContinueGame(e);
                    savegameManagerState.selectEntry(null);

                    event.consume();
                    hide(barPane);
                });
                buttons.getChildren().add(launch);
            }

            if (e.getInfo() != null && ctx.getInstallation().getDist().supportsDirectLaunch()) {
                ButtonBase launch;
                if (ctx.getInstallation().getType().debugModeSwitch().isPresent()) {
                    var splitButton = new SplitMenuButton();
                    splitButton.setText(AppI18n.get("continueGame"));

                    var debugItem = new MenuItem(AppI18n.get("debugMode"));
                    debugItem.setGraphic(new FontIcon("mdi-play"));
                    debugItem.getStyleClass().add("continue-button");
                    debugItem.setOnAction(event -> {
                        GameDistLauncher.continueSavegame(e, true);
                        savegameManagerState.selectEntry(null);
                        event.consume();
                        hide(barPane);
                    });
                    splitButton.getItems().add(debugItem);
                    launch = splitButton;
                } else {
                    launch = new Button(AppI18n.get("continueGame"));
                }

                launch.setGraphic(new FontIcon("mdi-play"));
                launch.getStyleClass().add("continue-button");
                launch.setOnAction(event -> {
                    GameDistLauncher.continueSavegame(e, false);
                    savegameManagerState.selectEntry(null);
                    event.consume();
                    hide(barPane);
                });
                buttons.getChildren().add(launch);
            }

            {
                Button help = new Button();
                help.setGraphic(new FontIcon("mdi-help-circle-outline"));
                help.getStyleClass().add("help-button");
                help.setAccessibleText("Help");
                help.setOnAction(event -> {
                    Hyperlinks.open(Hyperlinks.LAUNCH_GUIDE);
                    event.consume();
                });
                buttons.getChildren().add(help);
            }
        });

        return barPane;
    }

    private Region createBatchStatusBar(List<SavegameEntry<T, I>> entries) {
        BorderPane barPane = new BorderPane();
        barPane.getStyleClass().add(CLASS_STATUS_BAR);

        var game = savegameManagerState.getGame();
        Label text = new Label(
                AppI18n.get("savegamesSelected", entries.size()),
                GameGuiFactory.get(game).createIcon());
        AppFontSizes.xl(text);
        text.setGraphicTextGap(9);
        text.getStyleClass().add("text");
        barPane.setLeft(text);
        BorderPane.setAlignment(text, Pos.CENTER);

        HBox buttons = new HBox();
        buttons.setSpacing(10);
        buttons.setFillHeight(true);
        buttons.setAlignment(Pos.CENTER);
        barPane.setRight(buttons);

        {
            Button export = new Button(AppI18n.get("export"));
            export.setGraphic(new FontIcon("mdi-export"));
            export.getStyleClass().add(CLASS_EXPORT);
            export.setOnAction(event -> {
                SavegameActions.exportSavegames(entries);
                savegameManagerState.clearSelectedEntries();
                event.consume();
            });
            buttons.getChildren().add(export);
        }

        var context = SavegameContext.getContextIfExistent(entries.getFirst());
        if (context.isPresent() && PdxToolsHelper.shouldShowButton(context.get())) {
            Button analyze = new Button(AppI18n.get("analyze"));
            analyze.setGraphic(new FontIcon("mdi2c-chart-box-outline"));
            analyze.getStyleClass().add(CLASS_ANALYZE);
            analyze.setOnAction(event -> {
                SavegameActions.uploadToPdxTools(entries);
                event.consume();
            });
            buttons.getChildren().add(analyze);
        }

        {
            Button delete = new Button(AppI18n.get("delete"));
            delete.setGraphic(new FontIcon("mdi2t-trash-can-outline"));
            delete.setOnAction(event -> {
                if (AppDialog.confirm(
                        "deleteSavegamesTitle", AppI18n.observable("deleteSelectedSavegamesContent", entries.size()))) {
                    SavegameActions.delete(entries);
                    savegameManagerState.clearSelectedEntries();
                }
                event.consume();
            });
            buttons.getChildren().add(delete);
        }

        {
            Button clear = new Button();
            clear.setGraphic(new FontIcon("mdi-close"));
            GuiTooltips.install(clear, AppI18n.get("clearSelection"));
            clear.setAccessibleText("Clear selection");
            clear.setOnAction(event -> {
                savegameManagerState.clearSelectedEntries();
                event.consume();
            });
            buttons.getChildren().add(clear);
        }

        return barPane;
    }

    private boolean isBatchSelection() {
        return savegameManagerState.getSelectedEntries().size() > 1;
    }

    // Must be called on the platform thread
    private void updateBatch(Pane pane) {
        if (status == Status.RUNNING) {
            return;
        }

        if (isBatchSelection()) {
            status = Status.BATCH;
            show(pane, createBatchStatusBar(List.copyOf(savegameManagerState.getSelectedEntries())));
            return;
        }

        if (status == Status.BATCH) {
            hide(pane);
            status = Status.NONE;
            var sel = savegameManagerState.globalSelectedEntryProperty().get();
            if (sel != null) {
                select(pane, sel);
            }
        }
    }

    private void show(Pane pane, Region bar) {
        Platform.runLater(() -> {
            pane.getChildren().setAll(bar);
            bar.prefWidthProperty().bind(pane.widthProperty());
        });
    }

    private void hide(Pane pane) {
        Platform.runLater(() -> {
            pane.getChildren().clear();
        });
    }

    private void select(Pane pane, SavegameEntry<T, I> e) {
        Region bar = createEntryStatusBar(e);
        Platform.runLater(() -> {
            if (status == Status.RUNNING || isBatchSelection()) {
                return;
            }

            status = Status.SELECTED;
            show(pane, bar);
        });
    }

    private void unselect(Pane pane) {
        Platform.runLater(() -> {
            if (status == Status.RUNNING || isBatchSelection()) {
                return;
            }

            hide(pane);
            status = Status.NONE;
        });
    }

    private void setRunning(Pane pane, Game g) {
        // Create node before Platform thread to avoid async issues!
        Region bar = createRunningBar(g);
        Platform.runLater(() -> {
            show(pane, bar);
            status = Status.RUNNING;
        });
    }

    private void stopRunning(Pane pane) {
        hide(pane);
        status = Status.NONE;
        if (isBatchSelection()) {
            Platform.runLater(() -> updateBatch(pane));
            return;
        }

        var sel = savegameManagerState.globalSelectedEntryProperty().get();
        if (sel != null) {
            select(pane, sel);
        }
    }

    @Override
    protected Region createSimple() {
        Pane pane = new Pane();
        savegameManagerState.globalSelectedEntryProperty().addListener((c, o, n) -> {
            Platform.runLater(() -> {
                if (n != null && n.getState() == SavegameEntry.State.LOAD_FAILED) {
                    return;
                }

                if (n != null) {
                    select(pane, n);
                } else {
                    unselect(pane);
                }
            });
        });

        savegameManagerState.getSelectedEntries().addListener((ListChangeListener<? super SavegameEntry<T, I>>) c -> {
            Platform.runLater(() -> updateBatch(pane));
        });

        // The comp state is used, so the pane keeps the comp alive instead of the global property
        BindingsHelper.preserve(pane, this);
        Listeners.listenWeak(pane, this, GameAppManager.getInstance().activeGameProperty(), (p, comp, n) -> {
            if (n != null) {
                comp.setRunning(p, n.getGame());
            } else {
                comp.stopRunning(p);
            }
        });
        var g = GameAppManager.getInstance().activeGameProperty().get();
        if (g != null) {
            setRunning(pane, g.getGame());
        }

        return pane;
    }
}
