package com.crschnick.pdxu.io.savegame;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImperatorSavegameStructureTest {

    private static final UUID PLAYTHROUGH_ID = UUID.fromString("83bca2b6-0532-46ea-91e5-25603b6e5dfa");

    private static final String META = """
            version="2.0.5"
            date=452.4.2
            ironman=yes
            meta_player_name="Maurya"
            enabled_dlcs={
            \t"Heirs of Alexander"
            }
            iron=yes
            """;

    private static final String GAMESTATE = """
            speed=4
            random_seed=1
            game_configuration={
            \tironman=yes
            \tdifficulty=normal
            }
            playthrough_id="%s"
            played_country={
            \tcountry=424
            }
            """.formatted(PLAYTHROUGH_ID);

    private static byte[] createSavegame() {
        var header = new ModernHeader(1, 0, false, META.getBytes(StandardCharsets.UTF_8).length);
        return (header + "\n" + META + GAMESTATE).getBytes(StandardCharsets.UTF_8);
    }

    private static SavegameContent parse(byte[] bytes) throws Throwable {
        var type = SavegameType.IMPERATOR;
        return type.determineStructure(bytes).parse(bytes).orThrow().content;
    }

    @Test
    void parsesMetadataAndGamestate() throws Throwable {
        var content = parse(createSavegame());
        assertEquals("Maurya", content.get().getNodeForKey("meta_player_name").getString());
        assertEquals("452.4.2", content.get().getNodeForKey("date").getString());
        assertEquals(
                424,
                content.get()
                        .getNodeForKeys("played_country", "country")
                        .getLong());
        assertEquals(PLAYTHROUGH_ID, SavegameType.IMPERATOR.getCampaignIdHeuristic(content));
    }

    @Test
    void writesSavegameWithMatchingMetadataHeader() throws Throwable {
        var original = createSavegame();
        var file = Files.createTempFile("imperator", ".rome");
        try {
            SavegameStructure.IMPERATOR.write(file, parse(original));
            var written = Files.readAllBytes(file);

            var header = ModernHeader.determineHeaderForFile(written);
            assertFalse(header.binary());
            int metaStart = header.toString().length() + 1;
            var meta = new String(written, metaStart, (int) header.metaLength(), StandardCharsets.UTF_8);
            assertTrue(meta.startsWith("version="));
            assertTrue(meta.endsWith("iron=yes\n"));
            var gamestate = new String(
                    written, metaStart + (int) header.metaLength(), 5, StandardCharsets.UTF_8);
            assertEquals("speed", gamestate);

            // Writing the reparsed savegame again has to produce the same output.
            // The header contains a random part, so only the content after it is compared
            var file2 = Files.createTempFile("imperator", ".rome");
            try {
                SavegameStructure.IMPERATOR.write(file2, parse(written));
                var rewritten = Files.readAllBytes(file2);
                assertArrayEquals(
                        Arrays.copyOfRange(written, metaStart, written.length),
                        Arrays.copyOfRange(rewritten, metaStart, rewritten.length));
            } finally {
                Files.delete(file2);
            }
        } finally {
            Files.delete(file);
        }
    }

    @Test
    void disablesIronman() throws Throwable {
        var content = SavegameType.IMPERATOR.disableIronman(parse(createSavegame()));
        assertFalse(content.get().getNodeForKey("ironman").getBoolean());
        assertFalse(content.get().getNodeForKey("iron").getBoolean());
        assertFalse(content.get()
                .getNodeForKeys("game_configuration", "ironman")
                .getBoolean());
    }

    @Test
    void generatesNewCampaignId() throws Throwable {
        var content = parse(createSavegame());
        SavegameType.IMPERATOR.generateNewCampaignIdHeuristic(content);
        assertNotEquals(PLAYTHROUGH_ID, SavegameType.IMPERATOR.getCampaignIdHeuristic(content));
    }

    @Test
    void rejectsBinarySavegame() {
        var bytes = (new ModernHeader(1, 0, true, 0) + "\n").getBytes(StandardCharsets.UTF_8);
        assertTrue(SavegameType.IMPERATOR.isBinary(bytes));
        assertThrows(IllegalArgumentException.class, () -> SavegameStructure.IMPERATOR.parse(bytes));
    }

    @Test
    void detectsCompressedSavegameAsBinary() {
        var bytes = (new ModernHeader(1, 1, false, 0) + "\n").getBytes(StandardCharsets.UTF_8);
        assertTrue(SavegameType.IMPERATOR.isBinary(bytes));
    }
}
