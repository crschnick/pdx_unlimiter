package com.crschnick.pdxu.app.info.imperator;

import com.crschnick.pdxu.app.core.AppI18n;
import com.crschnick.pdxu.app.gui.game.GameImage;
import com.crschnick.pdxu.app.info.SavegameData;
import com.crschnick.pdxu.app.info.SimpleInfoComp;
import com.crschnick.pdxu.app.util.NumberFormatHelper;
import com.crschnick.pdxu.io.node.Node;
import com.crschnick.pdxu.io.savegame.SavegameContent;

import javafx.scene.image.Image;

public class ImperatorPopulationComp extends SimpleInfoComp {

    private int population;

    @Override
    protected void init(SavegameContent content, SavegameData<?> data) {
        population = data.imperator()
                .getTag()
                .getCountryNode(content.get())
                .flatMap(c -> c.getNodeForKeyIfExistent("total_population"))
                .map(Node::getInteger)
                .orElse(0);
    }

    @Override
    protected String getDisplayValue() {
        return NumberFormatHelper.formatCompact(population);
    }

    @Override
    protected Image getImage() {
        return GameImage.IMPERATOR_ICON_POPULATION;
    }

    @Override
    protected String getTooltip() {
        return AppI18n.get("population");
    }
}
