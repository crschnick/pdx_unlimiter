package com.crschnick.pdxu.app.info.imperator;

import com.crschnick.pdxu.app.info.*;
import com.crschnick.pdxu.io.savegame.SavegameContent;
import com.crschnick.pdxu.model.imperator.ImperatorTag;

public class ImperatorSavegameInfo extends SavegameInfo<ImperatorTag> {

    ImperatorRulerComp ruler;
    ImperatorGoldComp gold;
    ImperatorManpowerComp manpower;
    ImperatorStabilityComp stability;
    ImperatorPopulationComp population;
    ImperatorIronmanComp ironman;
    ModComp mods;
    DlcComp dlcs;
    VersionComp version;

    public ImperatorSavegameInfo() {}

    public ImperatorSavegameInfo(SavegameContent content) throws Exception {
        super(content);
    }

    @Override
    protected String getStyleClass() {
        return "imperator";
    }

    @Override
    protected Class<? extends SavegameData<ImperatorTag>> getDataClass() {
        return ImperatorSavegameData.class;
    }
}
