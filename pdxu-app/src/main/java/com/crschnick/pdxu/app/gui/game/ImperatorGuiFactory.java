package com.crschnick.pdxu.app.gui.game;

import com.crschnick.pdxu.app.info.SavegameInfo;
import com.crschnick.pdxu.app.info.imperator.ImperatorSavegameInfo;
import com.crschnick.pdxu.app.installation.Game;
import com.crschnick.pdxu.app.prefs.AppPrefs;
import com.crschnick.pdxu.app.util.ImageHelper;
import com.crschnick.pdxu.model.imperator.ImperatorTag;

import javafx.beans.binding.Bindings;
import javafx.scene.image.Image;
import javafx.scene.layout.Background;
import javafx.scene.layout.Pane;

public class ImperatorGuiFactory extends GameGuiFactory<ImperatorTag, ImperatorSavegameInfo> {

    @Override
    public Image tagImage(SavegameInfo<ImperatorTag> info, ImperatorTag tag) {
        if (tag == null) {
            return ImageHelper.DEFAULT_IMAGE;
        }

        return ImperatorCoatOfArmsCache.tagFlag(info, tag).orElseGet(() -> GameImage.getGameIcon(Game.IMPERATOR));
    }

    @Override
    public Pane background() {
        var bg = GameImage.backgroundNode(GameImage.IMPERATOR_BACKGROUND);
        bg.opacityProperty()
                .bind(Bindings.createDoubleBinding(
                        () -> AppPrefs.get().theme().getValue().isDark() ? 0.16 : 0.35,
                        AppPrefs.get().theme()));
        return bg;
    }

    @Override
    public Background createEntryInfoBackground(SavegameInfo<ImperatorTag> info) {
        return null;
    }
}
