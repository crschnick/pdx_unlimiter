package com.crschnick.pdxu.app.info.imperator;

import com.crschnick.pdxu.app.info.SavegameData;
import com.crschnick.pdxu.io.node.Node;
import com.crschnick.pdxu.io.savegame.SavegameContent;
import com.crschnick.pdxu.io.savegame.SavegameType;
import com.crschnick.pdxu.model.GameDateType;
import com.crschnick.pdxu.model.GameVersion;
import com.crschnick.pdxu.model.imperator.ImperatorTag;

import com.fasterxml.jackson.annotation.JsonTypeName;
import lombok.Getter;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@JsonTypeName("imperator")
public class ImperatorSavegameData extends SavegameData<ImperatorTag> {

    private ImperatorTag tag;
    private GameVersion version;

    @Getter
    private String countryName;

    @Override
    public ImperatorTag getTag() {
        return tag;
    }

    @Override
    public GameVersion getVersion() {
        return version;
    }

    @Override
    public List<ImperatorTag> getAllTags() {
        return tag != null ? List.of(tag) : List.of();
    }

    @Override
    protected void init(SavegameContent content) {
        var root = content.get();
        campaignHeuristic = SavegameType.IMPERATOR.getCampaignIdHeuristic(content);
        date = GameDateType.EU4.fromString(root.getNodeForKey("date").getString());
        ironman = root.getNodeForKeyIfExistent("ironman").map(Node::getBoolean).orElse(false);

        tag = ImperatorTag.getPlayerTag(root).orElse(null);
        observer = tag == null;
        countryName = root.getNodeForKeyIfExistent("meta_player_name")
                .map(Node::getString)
                .orElse(tag != null ? tag.getTag() : "Unknown");

        mods = root.getNodeForKeyIfExistent("enabled_mods")
                .map(Node::getNodeArray)
                .orElse(List.of())
                .stream()
                .map(Node::getString)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        dlcs = root.getNodeForKeyIfExistent("enabled_dlcs")
                .map(Node::getNodeArray)
                .orElse(List.of())
                .stream()
                .map(Node::getString)
                .collect(Collectors.toList());

        var v = root.getNodeForKey("version").getString();
        var m = Pattern.compile("(\\d+)\\.(\\d+)(?:\\.(\\d+))?").matcher(v);
        if (!m.find()) {
            throw new IllegalArgumentException("Could not parse Imperator version string: " + v);
        }
        version = new GameVersion(
                Integer.parseInt(m.group(1)),
                Integer.parseInt(m.group(2)),
                m.group(3) != null ? Integer.parseInt(m.group(3)) : 0,
                0);
    }
}
