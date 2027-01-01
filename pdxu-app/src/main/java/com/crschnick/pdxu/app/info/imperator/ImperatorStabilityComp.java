package com.crschnick.pdxu.app.info.imperator;

import com.crschnick.pdxu.app.core.AppI18n;
import com.crschnick.pdxu.app.gui.game.GameImage;
import com.crschnick.pdxu.app.info.SavegameData;
import com.crschnick.pdxu.app.info.SimpleInfoComp;
import com.crschnick.pdxu.io.node.Node;
import com.crschnick.pdxu.io.savegame.SavegameContent;

import javafx.scene.image.Image;

public class ImperatorStabilityComp extends SimpleInfoComp {

    private int stability;

    @Override
    protected void init(SavegameContent content, SavegameData<?> data) {
        stability = data.imperator()
                .getTag()
                .getCountryNode(content.get())
                .flatMap(c -> c.getNodeForKeysIfExistent("currency_data", "stability"))
                .map(Node::getDouble)
                .map(Double::intValue)
                .orElse(0);
    }

    @Override
    protected String getDisplayValue() {
        return String.valueOf(stability);
    }

    @Override
    protected Image getImage() {
        return GameImage.IMPERATOR_ICON_STABILITY;
    }

    @Override
    protected String getTooltip() {
        return AppI18n.get("stability");
    }
}
