package com.crschnick.pdxu.app.info.imperator;

import com.crschnick.pdxu.app.gui.game.GameImage;
import com.crschnick.pdxu.app.info.IronmanComp;

import javafx.scene.image.Image;

public class ImperatorIronmanComp extends IronmanComp {

    @Override
    protected Image getImage() {
        return GameImage.IMPERATOR_ICON_IRONMAN;
    }
}
