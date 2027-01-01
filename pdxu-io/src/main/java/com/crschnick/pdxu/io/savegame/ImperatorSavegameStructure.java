package com.crschnick.pdxu.io.savegame;

import com.crschnick.pdxu.io.node.ArrayNode;
import com.crschnick.pdxu.io.node.NodeWriter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

/**
 * Imperator savegames use the modern header format, but unlike CK3 the metadata is not wrapped in a meta_data block.
 * Instead, the first few top-level entries of the gamestate form the metadata section.
 */
public class ImperatorSavegameStructure extends ModernPlaintextSavegameStructure {

    // The first entry of the actual gamestate in all known versions
    private static final String GAMESTATE_START_KEY = "speed";

    // Only used if the start of the gamestate can't be found
    private static final Set<String> META_KEYS = Set.of(
            "save_game_version",
            "version",
            "date",
            "ironman",
            "meta_player_name",
            "enabled_dlcs",
            "started",
            "play_time",
            "iron",
            "enabled_mods",
            "sync_ai_tasks");

    public ImperatorSavegameStructure() {
        super(SavegameType.IMPERATOR);
    }

    @Override
    public void write(Path out, SavegameContent content) throws IOException {
        var gamestate = content.get("gamestate");

        int metaSize = getMetaSize(gamestate);
        var meta = gamestate.splice(0, metaSize);
        var rest = gamestate.splice(metaSize, gamestate.size() - metaSize);

        try (var gsOut = Files.newOutputStream(out)) {
            var metaBytes = NodeWriter.writeToBytes(meta, Integer.MAX_VALUE, "\t");
            // In contrast to CK3, the meta length includes the trailing new line
            var header = new ModernHeader(1, 0, false, metaBytes.length).toString();
            gsOut.write((header + "\n").getBytes(StandardCharsets.UTF_8));
            gsOut.write(metaBytes);
            NodeWriter.write(gsOut, StandardCharsets.UTF_8, rest, "\t", 0);
        }
    }

    private static int getMetaSize(ArrayNode gamestate) {
        // The metadata entries differ between game versions, so don't rely on knowing all of them
        for (int i = 0; i < gamestate.size(); i++) {
            if (GAMESTATE_START_KEY.equals(gamestate.getKeyAt(i))) {
                return i;
            }
        }

        int metaSize = 0;
        while (metaSize < gamestate.size()) {
            var key = gamestate.getKeyAt(metaSize);
            if (key == null || !META_KEYS.contains(key)) {
                break;
            }
            metaSize++;
        }
        return metaSize;
    }
}
