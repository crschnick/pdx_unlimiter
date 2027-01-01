package com.crschnick.pdxu.editor.adapter;

import com.crschnick.pdxu.app.installation.Game;
import com.crschnick.pdxu.editor.EditorState;
import com.crschnick.pdxu.editor.gui.GuiEditorNodeTagFactory;
import com.crschnick.pdxu.editor.node.EditorRealNode;
import com.crschnick.pdxu.io.node.NodePointer;

import javafx.scene.layout.Region;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ImperatorSavegameAdapter implements EditorSavegameAdapter {

    // The date is not included as it is only stored once, i.e. changing it is not limited to the main menu
    private static final Set<String> META_KEYS = Set.of(
            "save_game_version",
            "version",
            "ironman",
            "meta_player_name",
            "enabled_dlcs",
            "started",
            "play_time",
            "iron",
            "enabled_mods");

    private static final List<GuiEditorNodeTagFactory> FACTORIES = List.of(
            new GuiEditorNodeTagFactory.InfoNodeTagFactory(
                    META_KEYS,
                    "This node is part of the meta data of this savegame that is shown in the main menu. "
                            + "Editing it, excluding mods and DLCs, only changes the main menu display, not the actual data in-game.") {

                @Override
                public boolean checkIfApplicable(EditorState state, EditorRealNode node) {
                    // The metadata is not wrapped in its own node, and its keys are also used by unrelated nested nodes
                    return node.getParent() instanceof EditorRealNode parent
                            && parent.isRoot()
                            && super.checkIfApplicable(state, node);
                }
            });

    private static final Map<String, List<String>> DATABASES = Map.ofEntries(
            Map.entry("country", List.of("country", "country_database")),
            Map.entry("owner", List.of("country", "country_database")),
            Map.entry("controller", List.of("country", "country_database")),
            Map.entry("character", List.of("character", "character_database")),
            Map.entry("ruler", List.of("character", "character_database")),
            Map.entry("family", List.of("family", "families")),
            Map.entry("province", List.of("provinces")),
            Map.entry("capital", List.of("provinces")),
            Map.entry("location", List.of("provinces")));

    @Override
    public Game getGame() {
        return Game.IMPERATOR;
    }

    @Override
    public Map<String, NodePointer> createCommonJumps(EditorState state) {
        var countryId = NodePointer.builder()
                .name("played_country")
                .name("country")
                .build();
        var country = NodePointer.builder()
                .name("country")
                .name("country_database")
                .pointerEvaluation(countryId)
                .build();

        var map = new LinkedHashMap<String, NodePointer>();
        map.put("Mods", NodePointer.builder().name("enabled_mods").build());
        map.put("DLCs", NodePointer.builder().name("enabled_dlcs").build());
        map.put("Game configuration", NodePointer.builder().name("game_configuration").build());
        map.put("Player country", country);
        map.put(
                "Player capital",
                NodePointer.builder()
                        .name("provinces")
                        .pointerEvaluation(NodePointer.fromBase(country).name("capital").build())
                        .build());
        map.put("Diplomacy", NodePointer.builder().name("diplomacy").build());
        map.put("Provinces", NodePointer.builder().name("provinces").build());
        map.put(
                "Characters",
                NodePointer.builder().name("character").name("character_database").build());
        return map;
    }

    @Override
    public NodePointer createNodeJump(EditorState state, EditorRealNode node) {
        if (!state.isSavegame()) {
            return null;
        }

        return EditorSavegameAdapter.keyValueJump(node, (key, val) -> {
            if (val.isEmpty() || !val.chars().allMatch(Character::isDigit)) {
                return null;
            }

            var path = DATABASES.get(key);
            if (path == null) {
                return null;
            }

            var builder = NodePointer.builder();
            path.forEach(builder::name);
            return builder.name(val).build();
        });
    }

    @Override
    public javafx.scene.Node createNodeTag(EditorState state, EditorRealNode node, Region valueDisplay) {
        return FACTORIES.stream()
                .filter(fac -> fac.checkIfApplicable(state, node))
                .findFirst()
                .map(fac -> fac.create(state, node, valueDisplay))
                .orElse(null);
    }
}
