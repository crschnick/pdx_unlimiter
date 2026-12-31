package com.crschnick.pdxu.model.imperator;

import com.crschnick.pdxu.io.node.Node;
import com.crschnick.pdxu.model.GameColor;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

@NoArgsConstructor
@Getter
@AllArgsConstructor
@EqualsAndHashCode
public class ImperatorTag {

    private long id;
    private String tag;
    private String flag;
    private List<GameColor> colors;

    public static Optional<ImperatorTag> getPlayerTag(Node gamestate) {
        var id = gamestate.getNodeForKeyIfExistent("played_country")
                .flatMap(n -> n.getNodeForKeyIfExistent("country"))
                .map(Node::getLong);
        if (id.isEmpty()) {
            return Optional.empty();
        }

        return getCountryNode(gamestate, id.get()).map(country -> new ImperatorTag(
                id.get(),
                country.getNodeForKey("tag").getString(),
                country.getNodeForKeyIfExistent("flag").map(Node::getString).orElse(null),
                Stream.of("color", "color2", "color3")
                        .map(k -> country.getNodeForKeyIfExistent(k)
                                .filter(Node::isTagged)
                                .map(GameColor::fromColorNode))
                        .flatMap(Optional::stream)
                        .toList()));
    }

    private static Optional<Node> getCountryNode(Node gamestate, long id) {
        return gamestate.getNodeForKeysIfExistent("country", "country_database", String.valueOf(id))
                .filter(Node::isArray);
    }

    public Optional<Node> getCountryNode(Node gamestate) {
        return getCountryNode(gamestate, id);
    }
}
