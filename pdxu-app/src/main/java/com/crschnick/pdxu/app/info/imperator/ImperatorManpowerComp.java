package com.crschnick.pdxu.app.info.imperator;

import com.crschnick.pdxu.app.core.AppI18n;
import com.crschnick.pdxu.app.gui.game.GameImage;
import com.crschnick.pdxu.app.info.SavegameData;
import com.crschnick.pdxu.app.info.SimpleInfoComp;
import com.crschnick.pdxu.app.util.NumberFormatHelper;
import com.crschnick.pdxu.io.node.Node;
import com.crschnick.pdxu.io.savegame.SavegameContent;

import javafx.scene.image.Image;

public class ImperatorManpowerComp extends SimpleInfoComp {

    private double manpower;
    private double max;

    @Override
    protected void init(SavegameContent content, SavegameData<?> data) {
        var country = data.imperator().getTag().getCountryNode(content.get());
        manpower = country.flatMap(c -> c.getNodeForKeysIfExistent("currency_data", "manpower"))
                .map(Node::getDouble)
                .orElse(0.0);
        max = country.flatMap(c -> c.getNodeForKeyIfExistent("max_manpower"))
                .map(Node::getDouble)
                .orElse(0.0);
    }

    @Override
    protected String getDisplayValue() {
        return NumberFormatHelper.formatCompact(manpower * 1000.0) + " / " + NumberFormatHelper.formatCompact(max * 1000.0);
    }

    @Override
    protected Image getImage() {
        return GameImage.IMPERATOR_ICON_MANPOWER;
    }

    @Override
    protected String getTooltip() {
        return AppI18n.get("manpower");
    }
}
