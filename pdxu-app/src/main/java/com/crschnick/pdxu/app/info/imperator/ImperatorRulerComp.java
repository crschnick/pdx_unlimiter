package com.crschnick.pdxu.app.info.imperator;

import com.crschnick.pdxu.app.info.InfoNodes;
import com.crschnick.pdxu.app.info.SavegameData;
import com.crschnick.pdxu.app.info.SavegameInfoComp;
import com.crschnick.pdxu.io.node.Node;
import com.crschnick.pdxu.io.savegame.SavegameContent;

import javafx.scene.layout.Region;

import java.util.List;

import static com.crschnick.pdxu.app.gui.game.GameImage.*;

public class ImperatorRulerComp extends SavegameInfoComp {

    private String name;
    private String fullName;
    private int martial;
    private int finesse;
    private int charisma;
    private int zeal;

    @Override
    protected void init(SavegameContent content, SavegameData<?> data) {
        var ruler = data.imperator()
                .getTag()
                .getCountryNode(content.get())
                .flatMap(c -> c.getNodeForKeyIfExistent("monarch"))
                .flatMap(id -> content.get()
                        .getNodeForKeysIfExistent("character", "character_database", id.getString()))
                .filter(Node::isArray);
        if (ruler.isEmpty()) {
            return;
        }

        var r = ruler.get();
        name = r.getNodeForKeysIfExistent("first_name_loc", "name")
                .map(Node::getString)
                .orElse(null);
        if (name == null) {
            return;
        }

        fullName = r.getNodeForKeyIfExistent("family")
                .flatMap(f -> content.get().getNodeForKeysIfExistent("family", "families", f.getString(), "key"))
                .map(k -> name + " " + k.getString())
                .orElse(name);
        martial = getAttribute(r, "martial");
        finesse = getAttribute(r, "finesse");
        charisma = getAttribute(r, "charisma");
        zeal = getAttribute(r, "zeal");
    }

    private static int getAttribute(Node ruler, String name) {
        return ruler.getNodeForKeysIfExistent("attributes", name)
                .map(Node::getInteger)
                .orElse(0);
    }

    @Override
    public Region create(SavegameData<?> data) {
        if (name == null) {
            return null;
        }

        var stats = InfoNodes.createValueRow(List.of(
                new InfoNodes.ValueEntry(String.valueOf(martial), IMPERATOR_ICON_MARTIAL),
                new InfoNodes.ValueEntry(String.valueOf(finesse), IMPERATOR_ICON_FINESSE),
                new InfoNodes.ValueEntry(String.valueOf(charisma), IMPERATOR_ICON_CHARISMA),
                new InfoNodes.ValueEntry(String.valueOf(zeal), IMPERATOR_ICON_ZEAL)));
        return InfoNodes.createRulerNode(IMPERATOR_ICON_RULER, name, fullName, stats);
    }
}
