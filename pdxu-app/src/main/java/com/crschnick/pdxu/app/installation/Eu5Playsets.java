package com.crschnick.pdxu.app.installation;

import com.crschnick.pdxu.app.util.JacksonMapper;
import com.crschnick.pdxu.app.util.OsType;

import org.apache.commons.io.FilenameUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * EU5 has no launcher and manages its mods and DLCs in-game with playsets, which are stored in the playsets.json file.
 * If no playset is marked as active, the game loads all DLCs and no mods.
 */
class Eu5Playsets {

    // Use our own playset if no existing one matches, so that the contents of the user playsets are never changed
    private static final String PLAYSET_NAME = "Pdx-Unlimiter";

    static List<String> getEnabledMods(Path userDir) {
        return getActivePlayset(read(userDir)).map(Eu5Playsets::getEnabledMods).orElse(List.of());
    }

    private static List<String> getEnabledMods(JsonNode playset) {
        var ids = new ArrayList<String>();
        for (JsonNode mod : playset.path("orderedListMods")) {
            if (mod.path("isEnabled").asBoolean(false)) {
                ids.add(getModId(mod.path("path").asString("")));
            }
        }
        return ids;
    }

    static List<String> getDisabledDlcs(Path userDir) {
        return getActivePlayset(read(userDir)).map(Eu5Playsets::getDisabledDlcs).orElse(List.of());
    }

    private static List<String> getDisabledDlcs(JsonNode playset) {
        var ids = new ArrayList<String>();
        for (JsonNode dlc : playset.path("DLC")) {
            if (!dlc.path("isEnabled").asBoolean(true)) {
                ids.add(dlc.path("paradoxAppId").asString(""));
            }
        }
        return ids;
    }

    /**
     * Mods are referenced by their absolute path. As the game might see a different path than us, e.g. when using
     * Proton, only use the last two elements. These are either mod/name or steam-app-id/workshop-id.
     */
    static String getModId(String path) {
        var split = FilenameUtils.normalizeNoEndSeparator(path, true);
        if (split == null) {
            return path;
        }

        var elements = split.split("/");
        return elements.length < 2 ? split : elements[elements.length - 2] + "/" + elements[elements.length - 1];
    }

    static void activate(GameInstallation installation, List<GameMod> mods, List<GameDlc> dlcs) throws Exception {
        var userDir = installation.getUserDir();
        var type = installation.getType();

        var modsToUse =
                mods.stream().filter(mod -> mod.getContentPath().isPresent()).toList();
        var currentlyDisabledDlcs = installation.queryDisabledDlcs();
        var dlcsToDisable = installation.getDlcs().stream()
                .filter(dlc -> dlc.isAffectsCompatibility() ? !dlcs.contains(dlc) : currentlyDisabledDlcs.contains(dlc))
                .toList();

        // Keep the active playset if it already matches
        var modIds = modsToUse.stream()
                .map(mod -> type.getModLauncherId(installation, mod))
                .toList();
        if (getEnabledMods(userDir).equals(modIds)
                && new HashSet<>(currentlyDisabledDlcs).equals(new HashSet<>(dlcsToDisable))) {
            return;
        }

        var root = read(userDir);
        if (!root.has("file_version")) {
            root.put("file_version", "1.0.0");
        }
        var playsets = root.get("playsets") instanceof ArrayNode a ? a : root.putArray("playsets");

        ObjectNode matching = null;
        ObjectNode own = null;
        for (JsonNode playset : playsets) {
            if (playset instanceof ObjectNode o) {
                o.remove("isActive");
                if (matching == null && matches(installation, o, modIds, dlcsToDisable)) {
                    matching = o;
                }
                if (PLAYSET_NAME.equals(o.path("name").asString(""))) {
                    own = o;
                }
            }
        }

        // Prefer switching to an existing playset with the same contents
        if (matching != null) {
            matching.put("isActive", true);
        } else {
            fillPlayset(installation, own != null ? own : playsets.addObject(), modsToUse, dlcsToDisable);
        }

        // Serialize first to not end up with a truncated file on failure
        var out = JacksonMapper.getDefault().writeValueAsString(root);
        Files.writeString(getFile(userDir), out);
    }

    private static boolean matches(
            GameInstallation installation, JsonNode playset, List<String> modIds, List<GameDlc> dlcsToDisable) {
        // Playsets can contain outdated DLC entries that are not recognized, ignore these
        var disabledDlcs = getDisabledDlcs(playset).stream()
                .map(installation::getDlcForLauncherId)
                .flatMap(Optional::stream)
                .collect(Collectors.toSet());
        return getEnabledMods(playset).equals(modIds) && disabledDlcs.equals(new HashSet<>(dlcsToDisable));
    }

    private static void fillPlayset(
            GameInstallation installation, ObjectNode target, List<GameMod> modsToUse, List<GameDlc> dlcsToDisable)
            throws IOException {
        var type = installation.getType();
        target.removeAll();
        target.put("name", PLAYSET_NAME);
        target.put("isActive", true);
        // Retain the load order of the savegame
        target.put("isAutomaticallySorted", false);
        var modArray = target.putArray("orderedListMods");
        for (GameMod mod : modsToUse) {
            modArray.addObject()
                    .put("path", toGamePath(installation, mod.getContentPath().get()))
                    .put("isEnabled", true);
        }
        var dlcArray = target.putArray("DLC");
        for (GameDlc dlc : installation.getDlcs()) {
            dlcArray.addObject()
                    .put("paradoxAppId", type.getDlcLauncherId(installation, dlc))
                    .put("isEnabled", !dlcsToDisable.contains(dlc));
        }
    }

    private static Path getFile(Path userDir) {
        return userDir.resolve("playsets.json");
    }

    private static ObjectNode read(Path userDir) {
        var file = getFile(userDir);
        if (Files.exists(file) && JacksonMapper.getDefault().readTree(file.toFile()) instanceof ObjectNode o) {
            return o;
        }
        return JsonNodeFactory.instance.objectNode();
    }

    private static Optional<JsonNode> getActivePlayset(ObjectNode root) {
        for (JsonNode playset : root.path("playsets")) {
            if (playset.path("isActive").asBoolean(false)) {
                return Optional.of(playset);
            }
        }
        return Optional.empty();
    }

    private static String toGamePath(GameInstallation installation, Path path) throws IOException {
        var s = FilenameUtils.separatorsToUnix(path.toAbsolutePath().toString());

        // The Windows version is running in a wine prefix
        var isWine = OsType.ofLocal() != OsType.WINDOWS
                && installation.getDist().getExecutable().toString().endsWith(".exe");
        if (isWine) {
            var drive = s.indexOf("/drive_c/");
            s = drive != -1 ? "C:/" + s.substring(drive + "/drive_c/".length()) : "Z:" + s;
        }

        return s.endsWith("/") ? s : s + "/";
    }
}
