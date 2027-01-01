package com.crschnick.pdxu.app.info.imperator;

import com.crschnick.pdxu.app.core.AppI18n;
import com.crschnick.pdxu.app.gui.game.GameImage;
import com.crschnick.pdxu.app.info.SavegameData;
import com.crschnick.pdxu.app.info.SimpleInfoComp;
import com.crschnick.pdxu.app.util.NumberFormatHelper;
import com.crschnick.pdxu.io.node.Node;
import com.crschnick.pdxu.io.savegame.SavegameContent;

import javafx.scene.image.Image;

public class ImperatorGoldComp extends SimpleInfoComp {

    private double gold;
    private double income;

    @Override
    protected void init(SavegameContent content, SavegameData<?> data) {
        var country = data.imperator().getTag().getCountryNode(content.get());
        gold = country.flatMap(c -> c.getNodeForKeysIfExistent("currency_data", "gold"))
                .map(Node::getDouble)
                .orElse(0.0);
        income = country.flatMap(c -> c.getNodeForKeyIfExistent("estimated_monthly_income"))
                .map(Node::getDouble)
                .orElse(0.0);
    }

    @Override
    protected String getDisplayValue() {
        return NumberFormatHelper.formatCompact(gold) + " / " + NumberFormatHelper.formatCompactSigned(income);
    }

    @Override
    protected Image getImage() {
        return GameImage.IMPERATOR_ICON_GOLD;
    }

    @Override
    protected String getTooltip() {
        return AppI18n.get("treasuryGold") + " / " + AppI18n.get("monthlyIncome");
    }
}
