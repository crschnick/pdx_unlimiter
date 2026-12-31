package com.crschnick.pdxu.io.savegame;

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

    private static final Set<String> META_KEYS = Set.of(
            "version",
            "date",
            "ironman",
            "meta_player_name",
            "enabled_dlcs",
            "started",
            "play_time",
            "iron",
            "enabled_mods");

    public ImperatorSavegameStructure() {
        super(SavegameType.IMPERATOR);
    }

    @Override
    public void write(Path out, SavegameContent content) throws IOException {
        var gamestate = content.get("gamestate");

        int metaSize = 0;
        while (metaSize < gamestate.size() && META_KEYS.contains(gamestate.getKeyAt(metaSize))) {
            metaSize++;
        }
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
}
