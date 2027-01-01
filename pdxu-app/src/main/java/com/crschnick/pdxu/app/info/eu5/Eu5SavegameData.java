package com.crschnick.pdxu.app.info.eu5;

import com.crschnick.pdxu.app.info.SavegameData;
import com.crschnick.pdxu.io.node.Node;
import com.crschnick.pdxu.io.node.NodePointer;
import com.crschnick.pdxu.io.parser.ParseException;
import com.crschnick.pdxu.io.parser.TextFormatParser;
import com.crschnick.pdxu.io.savegame.SavegameContent;
import com.crschnick.pdxu.io.savegame.SavegameType;
import com.crschnick.pdxu.model.GameDateType;
import com.crschnick.pdxu.model.GameVersion;
import com.crschnick.pdxu.model.coa.CoatOfArms;
import com.crschnick.pdxu.model.eu5.Eu5Tag;

import com.fasterxml.jackson.annotation.JsonTypeName;
import lombok.Getter;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@JsonTypeName("eu5")
@Getter
public class Eu5SavegameData extends SavegameData<Eu5Tag> {

    private String name;
    private Eu5Tag tag;
    private List<Eu5Tag> allTags;
    private GameVersion version;
    private CoatOfArms tagCoa;

    @Override
    public Eu5Tag getTag() {
        return tag;
    }

    @Override
    public GameVersion getVersion() {
        return version;
    }

    @Override
    public List<Eu5Tag> getAllTags() {
        return allTags;
    }

    @Override
    public boolean isPlayableTag(SavegameContent content, Eu5Tag tag) {
        return content.get()
                        .getNodeForKeysIfExistent("countries", "database", String.valueOf(tag.getId()))
                        .filter(Node::isArray)
                        .flatMap(c -> c.getNodeForKeyIfExistent("owned_locations"))
                        .map(n -> n.getNodeArray().size())
                        .orElse(0)
                > 0;
    }

    @Override
    protected void init(SavegameContent content) {
        var allTags = Eu5Tag.allFromNode(content.get());
        var tagId = getPlayerId(content);
        init(content, tagId != null ? Eu5Tag.getTag(allTags, tagId).orElse(null) : null, allTags);
    }

    private static Long getPlayerId(SavegameContent content) {
        var countryId =
                NodePointer.builder().name("played_country").name("country").build();
        var countryNode = countryId.get(content.get());
        if (countryNode == null || !countryNode.isValue()) {
            return null;
        }

        var country = countryNode.getString();
        if (country.matches("\\d{1,18}")) {
            return Long.parseLong(country);
        }

        // Some savegames contain the country tag instead of the id
        var tags = content.get().getNodeForKeysIfExistent("countries", "tags").filter(Node::isArray);
        if (tags.isEmpty()) {
            return null;
        }

        var found = new ArrayList<Long>();
        tags.get().forEach((id, tag) -> {
            if (id != null && id.matches("\\d{1,18}") && tag.isValue() && country.equals(tag.getString())) {
                found.add(Long.parseLong(id));
            }
        });
        return found.size() > 0 ? found.getFirst() : null;
    }

    @Override
    protected void init(SavegameContent content, Eu5Tag tag, List<Eu5Tag> allTags) {
        campaignHeuristic = SavegameType.EU5.getCampaignIdHeuristic(content);
        this.allTags = allTags;
        this.tag = tag;

        var playerId = getPlayerId(content);
        var isPlayer = tag != null && playerId != null && tag.getId() == playerId;
        tagCoa = !isPlayer ? null : content.get()
                .getNodeForKeysIfExistent("metadata", "flag")
                .map(Node::getString)
                .map(s -> {
                    var toParse = s.getBytes(StandardCharsets.UTF_8);
                    try {
                        var parsed = TextFormatParser.eu5().parse("flag", toParse, 0, false);
                        return parsed.size() == 1
                                ? CoatOfArms.fromNode(parsed.getNodeArray().getFirst(), parent -> null)
                                : null;
                    } catch (ParseException e) {
                        return null;
                    }
                })
                .orElse(null);
        date = GameDateType.EU5.fromString(
                content.get().getNodeForKeys("metadata", "date").getString());
        mods = new LinkedHashSet<>();
        // This is a map of mod names to versions
        content.get()
                .getNodeForKeysIfExistent("metadata", "playthrough_playset_info", "latest_mods_used")
                .filter(Node::isArray)
                .ifPresent(n -> n.forEach((name, modVersion) -> mods.add(unquoteKey(name))));
        dlcs = content
                .get()
                .getNodeForKey("metadata")
                .getNodeForKeyIfExistent("enabled_dlcs")
                .map(Node::getNodeArray)
                .orElse(List.of())
                .stream()
                .map(Node::getString)
                .collect(Collectors.toList());
        name = content.get().getNodeForKeys("metadata").hasKey("player_country_name")
                ? content.get()
                        .getNodeForKey("metadata")
                        .getNodeForKey("player_country_name")
                        .getString()
                : content.get()
                        .getNodeForKey("metadata")
                        .getNodeForKey("playthrough_name")
                        .getString();
        ironman = content.get()
                .getNodeForKeysIfExistent("metadata", "ironman")
                .map(Node::getBoolean)
                .orElse(false);
        initVersion(content.get());
    }

    private static String unquoteKey(String key) {
        // In contrast to values, the quotes and escapes of keys are retained by the parser
        if (key.length() < 2 || !key.startsWith("\"") || !key.endsWith("\"")) {
            return key;
        }

        return key.substring(1, key.length() - 1).replaceAll("\\\\(.)", "$1");
    }

    private void initVersion(Node n) {
        Pattern p = Pattern.compile("(\\d+)\\.(\\d+)(?:\\.(\\d+))?");
        var string = n.getNodeForKeys("metadata", "version").getString();
        Matcher m = p.matcher(string);
        if (m.matches()) {
            version = new GameVersion(
                    Integer.parseInt(m.group(1)),
                    Integer.parseInt(m.group(2)),
                    m.group(3) != null ? Integer.parseInt(m.group(3)) : 0,
                    0);
        } else {
            throw new IllegalArgumentException("Could not parse EU5 version string: " + string);
        }
    }
}
