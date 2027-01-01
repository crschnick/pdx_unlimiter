package com.crschnick.pdxu.app.installation;

import com.crschnick.pdxu.app.core.AppSystemInfo;
import com.crschnick.pdxu.app.issue.ErrorEventFactory;
import com.crschnick.pdxu.app.issue.TrackEvent;
import com.crschnick.pdxu.app.util.FileSystemHelper;
import com.crschnick.pdxu.app.util.JacksonMapper;
import com.crschnick.pdxu.app.util.OsType;
import com.crschnick.pdxu.io.node.Node;
import com.crschnick.pdxu.io.parser.TextFormatParser;
import com.crschnick.pdxu.model.GameNamedVersion;
import com.crschnick.pdxu.model.GameVersion;

import org.apache.commons.io.FilenameUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

public interface GameInstallType {

    public static enum ModInfoStorageType {
        STORES_INFO,
        SAVEGAME_DOESNT_STORE_INFO,
        SAVEGAMES_AND_GAME_DONT_STORE_INFO
    }

    public static enum DlcInfoStorageType {
        SAVEGAME_STORES_INFO,
        SAVEGAME_DOESNT_STORE_INFO
    }

    GameInstallType EU4 = new StandardInstallType("eu4") {

        public String getCompatibleSavegameName(String name) {
            return Normalizer.normalize(super.getCompatibleSavegameName(name), Normalizer.Form.NFC)
                    .replaceAll("[^\\p{ASCII}]", "");
        }

        @Override
        public List<GameDlc> loadDlcs(Path directory) throws IOException {
            // Prefer builtin_dlcs in case of duplicates
            var dlcs = new ArrayList<GameDlc>();
            loadDlcsFromDirectory(directory.resolve("builtin_dlc"), dlcs);
            loadDlcsFromDirectory(getDlcPath(directory), dlcs);
            return dlcs;
        }

        @Override
        public DlcInfoStorageType getDlcInfoStorageType() {
            return DlcInfoStorageType.SAVEGAME_STORES_INFO;
        }

        public Path getSteamSpecificFile(Path p) {
            // Beta installs don't have the EmptySteamDepot but a steam_appid.txt
            var appIdFile = p.resolve("steam_appid.txt");
            if (Files.exists(appIdFile)) {
                return appIdFile;
            }
            return p.resolve("EmptySteamDepot");
        }

        @Override
        public Path getWindowsStoreLauncherDataPath(Path p) {
            return p.resolve("launcher");
        }

        @Override
        public Path getLocalisationsDirectory() {
            return Path.of("localisation");
        }

        @Override
        public List<Path> getBackgroundImageCandidates(Path p) {
            // Only use the launcher image, which is added to the pool automatically
            var candidates = new ArrayList<Path>();
            if (findLauncherBackgroundImage(p).isEmpty()) {
                // Older launcher and Windows Store layouts that don't have a theme file
                candidates.add(getLauncherDataPath(p).resolve("launcher-assets").resolve("app-background.png"));
                candidates.add(getWindowsStoreLauncherDataPath(p)
                        .resolve("launcher-assets")
                        .resolve("app-background.png"));
            }
            return candidates;
        }

        @Override
        public List<String> getLaunchArguments() {
            return List.of("-continuelastsave");
        }

        @Override
        public Optional<GameVersion> getVersion(String versionString) {
            Matcher m = Pattern.compile("\\w+\\s+v(\\d)\\.(\\d+)\\.(\\d+)\\.(\\d+)\\s+(\\w+)(?:\\.\\w+\\s.+)?")
                    .matcher(versionString);
            if (m.find()) {
                return Optional.of(new GameNamedVersion(
                        Integer.parseInt(m.group(1)),
                        Integer.parseInt(m.group(2)),
                        Integer.parseInt(m.group(3)),
                        Integer.parseInt(m.group(4)),
                        m.group(5)));
            } else {
                return Optional.empty();
            }
        }

        @Override
        public void writeLaunchConfig(Path userDir, String name, Instant lastPlayed, Path path, GameVersion version)
                throws IOException {
            var sgPath = FilenameUtils.separatorsToUnix(userDir.relativize(path).toString());
            ObjectNode n = JsonNodeFactory.instance
                    .objectNode()
                    .put("title", name)
                    .put("desc", "")
                    .put("date", lastPlayed.toString())
                    .put("filename", sgPath);
            JacksonMapper.getDefault()
                    .writeValue(userDir.resolve("continue_game.json").toFile(), n);
        }

        @Override
        public Path getIcon(Path p) {
            var old = p.resolve("launcher-assets").resolve("icon.png");
            if (Files.exists(old)) {
                return old;
            }

            var n = p.resolve("assets").resolve("icon.png");
            return n;
        }
    };

    GameInstallType HOI4 = new StandardInstallType("hoi4") {

        @Override
        public Path getLocalisationsDirectory() {
            return Path.of("localisation");
        }

        public String getDlcLauncherId(GameInstallation installation, GameDlc dlc) {
            var rel = installation.getInstallDir().relativize(dlc.getInfoFilePath());
            return FilenameUtils.separatorsToUnix(rel.toString());
        }

        public String getDlcSavegameId(GameInstallation installation, GameDlc dlc) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Path getWindowsStoreLauncherDataPath(Path p) {
            return p.resolve("launcher");
        }

        @Override
        public DlcInfoStorageType getDlcInfoStorageType() {
            return DlcInfoStorageType.SAVEGAME_DOESNT_STORE_INFO;
        }

        @Override
        public List<Path> getBackgroundImageCandidates(Path p) {
            return GameInstallType.numberedImages(p.resolve("gfx").resolve("loadingscreens"), "load_", 1, 9);
        }

        @Override
        public List<String> getLaunchArguments() {
            return List.of("-gdpr-compliant", "--continuelastsave");
        }

        @Override
        public Optional<GameVersion> getVersion(String versionString) {
            Matcher m = Pattern.compile("(\\w+)\\s+v(\\d)\\.(\\d+)\\.(\\d+)").matcher(versionString);
            if (m.find()) {
                return Optional.of(new GameNamedVersion(
                        Integer.parseInt(m.group(2)),
                        Integer.parseInt(m.group(3)),
                        Integer.parseInt(m.group(4)),
                        0,
                        m.group(1)));
            } else {
                return Optional.empty();
            }
        }

        @Override
        public Optional<String> debugModeSwitch() {
            return Optional.of("-debug");
        }

        @Override
        public void writeLaunchConfig(Path userDir, String name, Instant lastPlayed, Path path, GameVersion version)
                throws IOException {
            SimpleDateFormat d = new SimpleDateFormat("E MMM dd HH:mm:ss yyyy");
            ObjectNode n = JsonNodeFactory.instance
                    .objectNode()
                    .put("title", name)
                    .put("desc", "")
                    .put("date", d.format(new Date(lastPlayed.toEpochMilli())) + "\n")
                    .put(
                            "filename",
                            userDir.resolve("save games").relativize(path).toString())
                    .put("is_remote", false);
            JacksonMapper.getDefault()
                    .writeValue(userDir.resolve("continue_game.json").toFile(), n);
        }

        @Override
        public Path getIcon(Path p) {
            var old = p.resolve("launcher-assets").resolve("game-icon.png");
            if (Files.exists(old)) {
                return old;
            }

            var n = p.resolve("assets").resolve("game-icon.png");
            return n;
        }

        @Override
        public String getModSavegameId(GameInstallation installation, GameMod mod) {
            return mod.getName().orElse("invalid mod");
        }

        @Override
        public Optional<GameLanguage> determineLanguage(Path dir, Path userDir) throws Exception {
            var sf = userDir.resolve("pdx_settings.txt");
            if (!Files.exists(sf)) {
                return Optional.empty();
            }

            var node = TextFormatParser.text().parse(sf);
            var langId = node.getNodeForKeysIfExistent("\"System\"", "\"language\"", "value")
                    .map(Node::getString);
            return langId.flatMap(l -> Optional.ofNullable(GameLanguage.byId(l)));
        }
    };

    GameInstallType STELLARIS = new StandardInstallType("stellaris") {

        @Override
        public Path getLocalisationsDirectory() {
            return Path.of("localisation");
        }

        @Override
        public DlcInfoStorageType getDlcInfoStorageType() {
            return DlcInfoStorageType.SAVEGAME_STORES_INFO;
        }

        @Override
        public String getModSavegameId(GameInstallation installation, GameMod mod) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ModInfoStorageType getModInfoStorageType() {
            return ModInfoStorageType.SAVEGAME_DOESNT_STORE_INFO;
        }

        @Override
        public Path getWindowsStoreLauncherDataPath(Path p) {
            return p.resolve("launcher");
        }

        @Override
        public Path getIcon(Path p) {
            return p.resolve("gfx").resolve("exe_icon.bmp");
        }

        @Override
        public List<Path> getBackgroundImageCandidates(Path p) {
            var dir = p.resolve("gfx").resolve("loadingscreens");
            var candidates = GameInstallType.numberedImages(dir, "load_", 1, 20);
            // Some files are capitalized, e.g. Load_19.dds, which matters on case-sensitive file systems
            candidates.replaceAll(file -> {
                if (!Files.exists(file)) {
                    var capitalized = dir.resolve(
                            "L" + file.getFileName().toString().substring(1));
                    if (Files.exists(capitalized)) {
                        return capitalized;
                    }
                }
                return file;
            });
            return candidates;
        }

        @Override
        public List<String> getLaunchArguments() {
            return List.of("-gdpr-compliant", "--continuelastsave");
        }

        @Override
        public Optional<GameVersion> getVersion(String versionString) {
            Matcher m =
                    Pattern.compile("(\\w*\\s*)v?(\\d+)\\.(\\d+)(?:\\.(\\d+))?").matcher(versionString);
            if (m.find()) {
                return Optional.of(new GameNamedVersion(
                        Integer.parseInt(m.group(2)),
                        Integer.parseInt(m.group(3)),
                        m.groupCount() == 5 ? Integer.parseInt(m.group(4)) : 0,
                        0,
                        m.group(1).trim()));
            } else {
                return Optional.empty();
            }
        }

        @Override
        public void writeLaunchConfig(Path userDir, String name, Instant lastPlayed, Path path, GameVersion version)
                throws IOException {
            var sgPath = FilenameUtils.getBaseName(
                    FilenameUtils.separatorsToUnix(userDir.relativize(path).toString()));
            ObjectNode n = JsonNodeFactory.instance
                    .objectNode()
                    .put("title", sgPath)
                    .put("desc", name)
                    .put("date", "");
            JacksonMapper.getDefault()
                    .writeValue(userDir.resolve("continue_game.json").toFile(), n);
        }
    };

    GameInstallType CK3 = new StandardInstallType("binaries/ck3") {
        @Override
        public List<Path> getBackgroundImageCandidates(Path p) {
            var dir = p.resolve("game")
                    .resolve("gfx")
                    .resolve("interface")
                    .resolve("illustrations")
                    .resolve("loading_screens");
            var candidates = Stream.of("assassin", "baghdad", "castle", "council", "duel")
                    .map(s -> dir.resolve(s + ".dds"))
                    .collect(Collectors.toCollection(ArrayList::new));
            return candidates;
        }

        @Override
        public Path getLocalisationsDirectory() {
            return Path.of("game", "localization");
        }

        @Override
        public Optional<String> debugModeSwitch() {
            return Optional.of("-debug_mode");
        }

        @Override
        public List<String> getLaunchArguments() {
            return List.of("-gdpr-compliant", "--continuelastsave");
        }

        @Override
        public Optional<GameVersion> getVersion(String versionString) {
            Matcher m = Pattern.compile("(\\d)\\.(\\d+)\\.(\\d+)(?:\\.(\\d+))?\\s+\\((.+)\\)")
                    .matcher(versionString);
            if (m.find()) {
                var fourth = m.group(4) != null ? Integer.parseInt(m.group(4)) : 0;
                var name = m.group(5);
                return Optional.of(new GameNamedVersion(
                        Integer.parseInt(m.group(1)),
                        Integer.parseInt(m.group(2)),
                        Integer.parseInt(m.group(3)),
                        fourth,
                        name));
            } else {
                return Optional.empty();
            }
        }

        @Override
        public Path getDlcPath(Path p) {
            return p.resolve("game").resolve("dlc");
        }

        @Override
        public Optional<GameLanguage> determineLanguage(Path dir, Path userDir) throws Exception {
            var sf = userDir.resolve("pdx_settings.txt");
            if (!Files.exists(sf)) {
                return Optional.empty();
            }

            var node = TextFormatParser.text().parse(sf);
            var langId = node.getNodeForKeysIfExistent("\"System\"", "\"language\"", "value")
                    .map(Node::getString);
            return langId.flatMap(l -> Optional.ofNullable(GameLanguage.byId(l)));
        }

        public Path getSteamSpecificFile(Path p) {
            return p.resolve("binaries").resolve("steam_appid.txt");
        }

        public Path getLauncherDataPath(Path p) {
            return p.resolve("launcher");
        }

        @Override
        public Path getIcon(Path p) {
            return p.resolve("game").resolve("gfx").resolve("exe_icon.bmp");
        }

        public Path getModBasePath(Path p) {
            return p.resolve("game");
        }

        @Override
        public void writeLaunchConfig(Path userDir, String name, Instant lastPlayed, Path path, GameVersion version)
                throws IOException {
            SimpleDateFormat d = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
            var date = d.format(new Date(lastPlayed.toEpochMilli()));
            var sgPath = FilenameUtils.getBaseName(FilenameUtils.separatorsToUnix(
                    userDir.resolve("save games").relativize(path).toString()));
            ObjectNode n = JsonNodeFactory.instance
                    .objectNode()
                    .put("title", sgPath)
                    .put("desc", "")
                    .put("date", date);
            JacksonMapper.getDefault()
                    .writeValue(userDir.resolve("continue_game.json").toFile(), n);
        }
    };

    GameInstallType IMPERATOR = new StandardInstallType("binaries/imperator") {
        @Override
        public Path determineUserDir(Path p, String name) throws IOException {
            // The Steam folder is called "ImperatorRome", but the user data folder is just "Imperator"
            return super.determineUserDir(p, "Imperator");
        }

        @Override
        public List<Path> getBackgroundImageCandidates(Path p) {
            return List.of(p.resolve("launcher").resolve("assets").resolve("app-background.jpg"));
        }

        @Override
        public Path getLocalisationsDirectory() {
            return Path.of("game", "localization");
        }

        @Override
        public Optional<String> debugModeSwitch() {
            return Optional.of("-debug_mode");
        }

        @Override
        public List<String> getLaunchArguments() {
            // Imperator 2.0.5 frequently crashes with --continuelastsave if the Paradox account login finishes while the
            // savegame is loading. The session arguments from PdxLauncherSession make it log in before that.
            return List.of("-gdpr-compliant");
        }

        @Override
        public Optional<GameVersion> getVersion(String versionString) {
            Matcher m = Pattern.compile("(\\d+)\\.(\\d+)\\.(\\d+)").matcher(versionString);
            if (m.find()) {
                return Optional.of(new GameVersion(
                        Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)), 0));
            } else {
                return Optional.empty();
            }
        }

        @Override
        public Path getDlcPath(Path p) {
            return p.resolve("game").resolve("dlc");
        }

        @Override
        public Optional<GameLanguage> determineLanguage(Path dir, Path userDir) throws Exception {
            var sf = userDir.resolve("pdx_settings.txt");
            if (!Files.exists(sf)) {
                return Optional.empty();
            }

            var node = TextFormatParser.text().parse(sf);
            var langId = node.getNodeForKeysIfExistent("\"System\"", "\"language\"", "value")
                    .map(Node::getString);
            return langId.flatMap(l -> Optional.ofNullable(GameLanguage.byId(l)));
        }

        @Override
        public Path getSteamSpecificFile(Path p) {
            return p.resolve("binaries").resolve("steam_appid.txt");
        }

        @Override
        public Path getLauncherDataPath(Path p) {
            return p.resolve("launcher");
        }

        @Override
        public Path getIcon(Path p) {
            return p.resolve("game").resolve("gfx").resolve("exe_icon.bmp");
        }

        @Override
        public Path getModBasePath(Path p) {
            return p.resolve("game");
        }

        @Override
        public void writeLaunchConfig(Path userDir, String name, Instant lastPlayed, Path path, GameVersion version)
                throws IOException {
            // Same format as CK3, used by the --continuelastsave argument
            SimpleDateFormat d = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
            var date = d.format(new Date(lastPlayed.toEpochMilli()));
            var sgPath = FilenameUtils.getBaseName(FilenameUtils.separatorsToUnix(
                    userDir.resolve("save games").relativize(path).toString()));
            ObjectNode n = JsonNodeFactory.instance
                    .objectNode()
                    .put("title", sgPath)
                    .put("desc", "")
                    .put("date", date);
            JacksonMapper.getDefault()
                    .writeValue(userDir.resolve("continue_game.json").toFile(), n);
        }
    };

    GameInstallType CK2 = new StandardInstallType(OsType.ofLocal() == OsType.WINDOWS ? "CK2game" : "ck2") {

        @Override
        public Path determineUserDir(Path p, String name) throws IOException {
            if (OsType.ofLocal() == OsType.LINUX) {
                return AppSystemInfo.ofCurrent()
                        .getUserHome()
                        .resolve(".paradoxinteractive")
                        .resolve("Crusader Kings II");
            }

            return super.determineUserDir(p, name);
        }

        @Override
        public Path getSavegamesWatchDir(GameInstallation installation) {
            return installation.getUserDir();
        }

        @Override
        public Path getLocalisationsDirectory() {
            return Path.of("localisation");
        }

        public String getCompatibleSavegameName(String name) {
            return Normalizer.normalize(super.getCompatibleSavegameName(name), Normalizer.Form.NFC)
                    .replaceAll("[^\\p{ASCII}]", "");
        }

        @Override
        public ModInfoStorageType getModInfoStorageType() {
            return ModInfoStorageType.SAVEGAME_DOESNT_STORE_INFO;
        }

        @Override
        public Optional<Path> getLegacyLauncherExecutable(Path p) {
            return Optional.of(getExecutable(p));
        }

        @Override
        public List<Path> getBackgroundImageCandidates(Path p) {
            // load_0 is only the game logo
            return GameInstallType.numberedImages(p.resolve("gfx").resolve("loadingscreens"), "load_", 1, 20);
        }

        @Override
        public List<String> getLaunchArguments() {
            return List.of("-skiplauncher");
        }

        @Override
        public void writeLaunchConfig(Path userDir, String name, Instant lastPlayed, Path path, GameVersion version) {}

        @Override
        public Path getIcon(Path p) {
            return p.resolve("gfx").resolve("CK2_icon.bmp");
        }

        @Override
        public Optional<GameLanguage> determineLanguage(Path dir, Path userDir) throws Exception {
            var sf = userDir.resolve("settings.txt");
            if (!Files.exists(sf)) {
                return Optional.empty();
            }

            var node = TextFormatParser.text().parse(sf);
            var langId = node.getNodeForKeysIfExistent("gui", "language");
            return langId.map(value -> GameLanguage.byId(value.getString()));
        }

        @Override
        public Optional<GameVersion> determineVersionFromInstallation(Path p) {
            return Optional.of(new GameVersion(3, 3, 3, 0));
        }

        @Override
        public List<String> getEnabledMods(Path dir, Path userDir) throws Exception {
            var sf = userDir.resolve("settings.txt");
            if (!Files.exists(sf)) {
                return List.of();
            }

            var node = TextFormatParser.text().parse(sf);
            var mods = node.getNodeForKeyIfExistent("last_mods");
            if (mods.isEmpty()) {
                return List.of();
            }

            return mods.get().getNodeArray().stream().map(n -> n.getString()).collect(Collectors.toList());
        }
    };

    static enum Vic2InstallType {
        BASE_GAME,
        A_HOUSE_DIVIDED,
        HEART_OF_DARKNESS
    }

    GameInstallType VIC2 = new StandardInstallType("v2game") {

        @Override
        public Path getSavegamesWatchDir(GameInstallation installation) {
            return installation.getUserDir();
        }

        @Override
        public Path determineUserDir(Path p, String name) throws IOException {
            var userDirFile = p.resolve("userdir.txt");
            if (Files.exists(userDirFile)) {
                var s = Files.readString(userDirFile).trim();
                if (!s.isEmpty()) {
                    return Path.of(Files.readString(userDirFile));
                }
            }

            // The data directory uses the roman numeral
            return FileSystemHelper.getParadoxDocumentsPath()
                    .resolve("Paradox Interactive")
                    .resolve("Victoria II");
        }

        @Override
        public Path getLocalisationsDirectory() {
            return Path.of("localisation");
        }

        public String getCompatibleSavegameName(String name) {
            return Normalizer.normalize(super.getCompatibleSavegameName(name), Normalizer.Form.NFC)
                    .replaceAll("[^\\p{ASCII}]", "");
        }

        @Override
        public ModInfoStorageType getModInfoStorageType() {
            return ModInfoStorageType.SAVEGAMES_AND_GAME_DONT_STORE_INFO;
        }

        @Override
        public Optional<Path> getLegacyLauncherExecutable(Path p) {
            return Optional.of(p.resolve("victoria2.exe"));
        }

        @Override
        public Optional<String> debugModeSwitch() {
            return Optional.empty();
        }

        @Override
        public List<Path> getBackgroundImageCandidates(Path p) {
            return GameInstallType.numberedImages(p.resolve("gfx").resolve("loadingscreens"), "load_", 1, 7);
        }

        @Override
        public Path getSteamSpecificFile(Path p) {
            return p.resolve("42960_install.vdf");
        }

        @Override
        public List<String> getLaunchArguments() {
            return List.of();
        }

        @Override
        public void writeLaunchConfig(Path userDir, String name, Instant lastPlayed, Path path, GameVersion version) {}

        @Override
        public Optional<GameLanguage> determineLanguage(Path dir, Path userDir) throws Exception {
            var sf = userDir.resolve("settings.txt");
            if (!Files.exists(sf)) {
                return Optional.empty();
            }

            var node = TextFormatParser.text().parse(sf);
            var langId = node.getNodeForKey("gui").getNodeForKey("language").getString();
            return Optional.ofNullable(GameLanguage.byId(langId));
        }

        @Override
        public Path getIcon(Path p) {
            return p.resolve("load_bg.jpg");
        }

        @Override
        public Optional<GameVersion> determineVersionFromInstallation(Path p) {
            return Optional.of(new GameVersion(3, 4, 0, 0));
        }

        @Override
        public List<String> getEnabledMods(Path dir, Path userDir) {
            return List.of();
        }
    };

    GameInstallType VIC3 = new StandardInstallType("binaries/victoria3") {

        @Override
        public Path getLocalisationsDirectory() {
            return Path.of("game", "localization");
        }

        @Override
        public String getModSavegameId(GameInstallation installation, GameMod mod) {
            return mod.getName().orElse("?");
        }

        @Override
        public String getDlcSavegameId(GameInstallation installation, GameDlc dlc) {
            return dlc.getName();
        }

        @Override
        public List<Path> getBackgroundImageCandidates(Path p) {
            return GameInstallType.numberedImages(
                            p.resolve("game").resolve("gfx").resolve("loadingscreens"), "victoria3_load_", 0, 9);
        }

        @Override
        public Optional<String> debugModeSwitch() {
            return Optional.of("-debug_mode");
        }

        @Override
        public List<String> getLaunchArguments() {
            return List.of("-gdpr-compliant", "--continuelastsave");
        }

        @Override
        public Optional<GameVersion> getVersion(String versionString) {
            Matcher m = Pattern.compile("(\\d)\\.(\\d+)\\.(\\d+)(?:\\.(\\d+))?\\s+\\((.+)\\)")
                    .matcher(versionString);
            if (m.find()) {
                var fourth = m.group(4) != null ? Integer.parseInt(m.group(4)) : 0;
                var name = m.group(5);
                return Optional.of(new GameNamedVersion(
                        Integer.parseInt(m.group(1)),
                        Integer.parseInt(m.group(2)),
                        Integer.parseInt(m.group(3)),
                        fourth,
                        name));
            } else {
                return Optional.empty();
            }
        }

        @Override
        public Path getDlcPath(Path p) {
            return p.resolve("game").resolve("dlc");
        }

        @Override
        public Optional<GameLanguage> determineLanguage(Path dir, Path userDir) throws Exception {
            return determineLanguageFromJsonSettings(userDir);
        }

        public Path getSteamSpecificFile(Path p) {
            return null;
        }

        public Path getLauncherDataPath(Path p) {
            return p.resolve("launcher");
        }

        @Override
        public Path getIcon(Path p) {
            return p.resolve("game").resolve("gfx").resolve("exe_icon.bmp");
        }

        public Path getModBasePath(Path p) {
            return p.resolve("game");
        }

        @Override
        public void writeLaunchConfig(Path userDir, String name, Instant lastPlayed, Path path, GameVersion version)
                throws IOException {
            SimpleDateFormat d = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
            var date = d.format(new Date(lastPlayed.toEpochMilli()));
            var sgPath = FilenameUtils.getBaseName(FilenameUtils.separatorsToUnix(
                    userDir.resolve("save games").relativize(path).toString()));
            var rawVersion = String.format("%s.%s.%s", version.getFirst(), version.getSecond(), version.getThird());
            ObjectNode n = JsonNodeFactory.instance
                    .objectNode()
                    .put("title", sgPath)
                    .put("desc", "")
                    .put("date", date)
                    .put("rawVersion", rawVersion);
            JacksonMapper.getDefault()
                    .writeValue(userDir.resolve("continue_game.json").toFile(), n);
        }

        public List<String> getEnabledMods(Path dir, Path userDir) throws Exception {
            var file = userDir.resolve("content_load.json");
            if (!Files.exists(file)) {
                return List.of();
            }

            var node = JacksonMapper.getDefault().readTree(file.toFile());
            if (node.get("enabledMods") == null) {
                return List.of();
            }

            return StreamSupport.stream(node.required("enabledMods").spliterator(), false)
                    .map(n -> n.required("path").stringValue())
                    .collect(Collectors.toList());
        }

        public List<String> getDisabledDlcs(Path dir, Path userDir) throws Exception {
            var file = userDir.resolve("content_load.json");
            if (!Files.exists(file)) {
                return List.of();
            }

            var node = JacksonMapper.getDefault().readTree(file.toFile());
            if (node.get("disabledDLC") == null) {
                return List.of();
            }

            return StreamSupport.stream(node.required("disabledDLC").spliterator(), false)
                    .map(n -> n.required("paradoxAppId").stringValue())
                    .collect(Collectors.toList());
        }

        public void writeModAndDlcLoadFile(GameInstallation installation, List<GameMod> mods, List<GameDlc> dlcs)
                throws Exception {
            var file = installation.getUserDir().resolve("content_load.json");
            ObjectNode n = JsonNodeFactory.instance.objectNode();

            var modsToUse = mods;
            n.putArray("enabledMods")
                    .addAll(modsToUse.stream()
                            .map(d -> d.getContentPath())
                            .filter(path -> path.isPresent())
                            .map(s -> JsonNodeFactory.instance
                                    .objectNode()
                                    .put("path", s.get().toString()))
                            .toList());

            var availableDlcs = installation.getDlcs();
            var currentlyDisabledDlcs = installation.queryDisabledDlcs();
            var dlcsToDisable = availableDlcs.stream()
                    .filter(gameDlc -> (gameDlc.isAffectsCompatibility() && !dlcs.contains(gameDlc))
                            || (!gameDlc.isAffectsCompatibility() && currentlyDisabledDlcs.contains(gameDlc)))
                    .toList();

            n.putArray("disabledDLC")
                    .addAll(dlcsToDisable.stream()
                            .map(dlc -> getDlcLauncherId(installation, dlc))
                            .map(s -> JsonNodeFactory.instance.objectNode().put("paradoxAppId", s))
                            .toList());
            JacksonMapper.getDefault().writeValue(file.toFile(), n);
        }

        public List<GameMod> loadMods(GameInstallation installation) throws IOException {
            return loadMetadataMods(installation);
        }

        public String getDlcLauncherId(GameInstallation installation, GameDlc dlc) {
            return FilenameUtils.getBaseName(
                    dlc.getInfoFilePath().getParent().getFileName().toString());
        }
    };

    GameInstallType EU5 = new StandardInstallType("binaries/eu5") {

        @Override
        public Path getExecutable(Path p) {
            if (OsType.ofLocal() == OsType.MACOS) {
                var crossover = p.resolve("binaries", "eu5.exe");
                if (Files.exists(crossover)) {
                    return crossover;
                }
            }

            return super.getExecutable(p);
        }

        @Override
        public Path determineUserDir(Path p, String name) throws IOException {
            if (OsType.ofLocal() == OsType.MACOS) {
                var crossover = p.resolve("binaries", "eu5.exe");
                if (Files.exists(crossover)) {
                    return FileSystemHelper.getParadoxDocumentsPath()
                            .resolve("Paradox Interactive")
                            .resolve(name);
                }
            }

            return super.determineUserDir(p, name);
        }

        @Override
        public Path getLocalisationsDirectory() {
            return Path.of("game", "main_menu", "localization");
        }

        @Override
        public Optional<GameVersion> determineVersionFromInstallation(Path p) {
            try {
                var branchFile = p.resolve("caesar_branch.txt");
                if (Files.exists(branchFile)) {
                    var s = Files.readString(branchFile);
                    var split = s.split("/", 2);
                    if (split.length != 2) {
                        return Optional.empty();
                    }

                    var ver = split[1].trim();
                    var m = Pattern.compile("^(\\d+)\\.(\\d+)\\.(\\d+)").matcher(ver);
                    if (m.find()) {
                        return Optional.of(new GameVersion(
                                Integer.parseInt(m.group(1)),
                                Integer.parseInt(m.group(2)),
                                Integer.parseInt(m.group(3)),
                                0));
                    }
                }

                // TODO: Find a solution for EU5 version parsing for 1.2+

                var expeditionsDir = p.resolve("game/in_game/common/expedition_types");
                if (Files.exists(expeditionsDir)) {
                    return Optional.of(new GameVersion(1, 4, 0, 0));
                }

                var romagnolFile = p.resolve("game/in_game/common/advances/culture_romagnol.txt");
                if (Files.exists(romagnolFile)) {
                    return Optional.of(new GameVersion(1, 3, 0, 0));
                }

                return Optional.of(new GameVersion(1, 2, 0, 0));
            } catch (Exception e) {
                ErrorEventFactory.fromThrowable(e).handle();
                return Optional.empty();
            }
        }

        @Override
        public String getModSavegameId(GameInstallation installation, GameMod mod) {
            return mod.getName().orElse("?");
        }

        @Override
        public String getDlcSavegameId(GameInstallation installation, GameDlc dlc) {
            return dlc.getName();
        }

        @Override
        public List<Path> getBackgroundImageCandidates(Path p) {
            var def = p.resolve("game")
                    .resolve("loading_screen")
                    .resolve("gfx")
                    .resolve("loadingscreens")
                    .resolve("startscreen.dds");
            var available = new ArrayList<Path>();
            try (var stream = Files.list(
                    p.resolve("game").resolve("loading_screen").resolve("gfx").resolve("loading_screen_assets"))) {
                var numberDirs = stream.toList();
                for (Path numberDir : numberDirs) {
                    if (!numberDir.getFileName().toString().matches("\\d+")) {
                        continue;
                    }

                    try (var imgStream = Files.list(numberDir.resolve("images"))) {
                        var imgs = imgStream.toList();
                        for (Path img : imgs) {
                            // Base layer, either named like x_00.dds or x_00_metadata_os3840x2160_d0x0.dds
                            // Only use the scenes that work well as a background
                            if (img.getFileName()
                                    .toString()
                                    .matches("loading_screen_damascus_ambassadors_00(_metadata_.+)?\\.dds")) {
                                available.add(img);
                            }
                        }
                    }
                }
            } catch (IOException e) {
                ErrorEventFactory.fromThrowable(e).handle();
            }

            if (available.isEmpty()) {
                available.add(def);
            }

            return available;
        }

        @Override
        public Optional<String> debugModeSwitch() {
            return Optional.of("-debug_mode");
        }

        @Override
        public List<String> getLaunchArguments() {
            return List.of("-gdpr-compliant", "--continuelastsave");
        }

        @Override
        public Path getDlcPath(Path p) {
            return p.resolve("game").resolve("dlc");
        }

        @Override
        public Optional<GameLanguage> determineLanguage(Path dir, Path userDir) throws Exception {
            return determineLanguageFromJsonSettings(userDir);
        }

        public Path getSteamSpecificFile(Path p) {
            return null;
        }

        @Override
        public Path getIcon(Path p) {
            return p.resolve("game").resolve("loading_screen").resolve("gfx").resolve("exe_icon.bmp");
        }

        public Path getModBasePath(Path p) {
            return p.resolve("game");
        }

        @Override
        public void writeLaunchConfig(Path userDir, String name, Instant lastPlayed, Path path, GameVersion version)
                throws IOException {
            SimpleDateFormat d = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
            var date = d.format(new Date(lastPlayed.toEpochMilli()));
            var sgPath = FilenameUtils.getBaseName(FilenameUtils.separatorsToUnix(
                    userDir.resolve("save games").relativize(path).toString()));
            var rawVersion = String.format("%s.%s.%s", version.getFirst(), version.getSecond(), version.getThird());
            ObjectNode n = JsonNodeFactory.instance
                    .objectNode()
                    .put("title", sgPath)
                    .put("desc", "")
                    .put("date", date)
                    .put("rawGameVersion", rawVersion);
            JacksonMapper.getDefault()
                    .writeValue(userDir.resolve("continue_game.json").toFile(), n);
        }

        public List<String> getEnabledMods(Path dir, Path userDir) throws Exception {
            return Eu5Playsets.getEnabledMods(userDir);
        }

        public List<String> getDisabledDlcs(Path dir, Path userDir) throws Exception {
            return Eu5Playsets.getDisabledDlcs(userDir);
        }

        public void writeModAndDlcLoadFile(GameInstallation installation, List<GameMod> mods, List<GameDlc> dlcs)
                throws Exception {
            Eu5Playsets.activate(installation, mods, dlcs);
        }

        public List<GameMod> loadMods(GameInstallation installation) throws IOException {
            return loadMetadataMods(installation);
        }

        @Override
        public String getModLauncherId(GameInstallation installation, GameMod mod) {
            var dir = mod.getModFile().getParent().getParent();
            return Eu5Playsets.getModId(dir.toString());
        }

        public String getDlcLauncherId(GameInstallation installation, GameDlc dlc) {
            // The directory name has a different case than the name used in playsets
            return dlc.getName();
        }
    };

    private static Optional<GameLanguage> determineLanguageFromJsonSettings(Path userDir) {
        var sf = userDir.resolve("pdx_settings.json");
        if (!Files.exists(sf)) {
            return Optional.empty();
        }

        try {
            var node = JacksonMapper.getDefault().readTree(sf.toFile());
            var id = Optional.ofNullable(node.get("System")).flatMap(n -> Optional.ofNullable(n.get("language")));
            return id.flatMap(l -> Optional.ofNullable(GameLanguage.byId(l.asString())));
        } catch (JacksonException e) {
            // A broken settings file should not prevent the installation from being loaded
            ErrorEventFactory.fromThrowable(e).expected().omit().handle();
            return Optional.empty();
        }
    }

    private static List<GameMod> loadMetadataMods(GameInstallation installation) throws IOException {
        var modPaths = new ArrayList<Path>();

        var workshop = installation.getDist().getWorkshopDir();
        if (workshop.isPresent() && Files.isDirectory(workshop.get())) {
            try (var list = Files.list(workshop.get())) {
                modPaths.addAll(list.toList());
            }
        }

        var userDirMods = installation.getUserDir().resolve("mod");
        if (Files.isDirectory(userDirMods)) {
            try (var list = Files.list(userDirMods)) {
                modPaths.addAll(list.toList());
            }
        }

        var mods = new ArrayList<GameMod>();
        modPaths.forEach(f -> {
            GameMod.fromVictoria3Directory(f).ifPresent(m -> {
                mods.add(m);
                TrackEvent.debug("Found mod " + m.getName().orElse("?") + " at "
                        + m.getContentPath().orElse(null) + ".");
            });
        });
        return mods;
    }

    /**
     * The game-specific images that can be used as a background. They don't have to exist.
     */
    List<Path> getBackgroundImageCandidates(Path p);

    /**
     * All existing background images, i.e. the launcher background image, if available, plus the existing candidates.
     */
    default List<Path> getBackgroundImagePool(Path p) {
        var pool = new ArrayList<Path>();
        findLauncherBackgroundImage(p).ifPresent(pool::add);
        getBackgroundImageCandidates(p).stream().filter(Files::isRegularFile).forEach(pool::add);
        return pool;
    }

    /**
     * Picks a random image out of the pool.
     * If the pool is empty, returns the first candidate so that the missing file is still reported when loading.
     */
    default Path chooseBackgroundImage(Path p) {
        var pool = getBackgroundImagePool(p);
        if (pool.isEmpty()) {
            var candidates = getBackgroundImageCandidates(p);
            return candidates.isEmpty() ? null : candidates.getFirst();
        }
        return pool.get(new Random().nextInt(pool.size()));
    }

    static List<Path> numberedImages(Path dir, String prefix, int from, int toInclusive) {
        var list = new ArrayList<Path>();
        for (int i = from; i <= toInclusive; i++) {
            list.add(dir.resolve(prefix + i + ".dds"));
        }
        return list;
    }

    /**
     * Resolves the background image used by the Paradox launcher.
     * The launcher downloads its themes and caches them as %APPDATA%/Paradox Interactive/launcher-v2/cache/<gameId>-background.
     * If that cache is not available, falls back to the theme shipped with the installation by following
     * launcher-settings.json -> themeFile -> background.backgroundImage.
     */
    default Optional<Path> findLauncherBackgroundImage(Path p) {
        var launcherSettings = getLauncherDataPath(p).resolve("launcher-settings.json");
        if (!Files.isRegularFile(launcherSettings)) {
            return Optional.empty();
        }

        try {
            var settings = JacksonMapper.getDefault().readTree(launcherSettings.toFile());

            var gameIdNode = settings.get("gameId");
            if (OsType.ofLocal() == OsType.WINDOWS && gameIdNode != null && gameIdNode.isString()) {
                var cached = AppSystemInfo.ofWindows()
                        .getRoamingAppData()
                        .resolve("Paradox Interactive")
                        .resolve("launcher-v2")
                        .resolve("cache")
                        .resolve(gameIdNode.stringValue() + "-background");
                if (Files.isRegularFile(cached)) {
                    return Optional.of(cached);
                }
            }

            var themeFileNode = settings.get("themeFile");
            if (themeFileNode == null || !themeFileNode.isString()) {
                return Optional.empty();
            }

            var themeFile = launcherSettings.getParent().resolve(themeFileNode.stringValue()).normalize();
            if (!Files.isRegularFile(themeFile)) {
                return Optional.empty();
            }

            var theme = JacksonMapper.getDefault().readTree(themeFile.toFile());
            var bgNode = theme.path("background").get("backgroundImage");
            if (bgNode == null || !bgNode.isString()) {
                return Optional.empty();
            }

            var bg = themeFile.getParent().resolve(bgNode.stringValue()).normalize();
            return Files.isRegularFile(bg) ? Optional.of(bg) : Optional.empty();
        } catch (Exception e) {
            ErrorEventFactory.fromThrowable(e).omit().handle();
            return Optional.empty();
        }
    }

    default Optional<GameVersion> determineVersionFromInstallation(Path p) {
        return Optional.empty();
    }

    List<String> getLaunchArguments();

    Path getExecutable(Path p);

    Path getProtonExecutable(Path p);

    String getProtonExecutableName();

    default Optional<GameVersion> getVersion(String versionString) {
        throw new UnsupportedOperationException();
    }

    default Optional<GameLanguage> determineLanguage(Path dir, Path userDir) throws Exception {
        return Optional.empty();
    }

    default Path getDlcPath(Path p) {
        return p.resolve("dlc");
    }

    default Path getSavegamesWatchDir(GameInstallation installation) {
        return installation.getUserDir().resolve("save games");
    }

    default List<GameDlc> loadDlcs(Path p) throws IOException {
        var dlcs = new ArrayList<GameDlc>();
        loadDlcsFromDirectory(getDlcPath(p), dlcs);
        return dlcs;
    }

    default void loadDlcsFromDirectory(Path directory, List<GameDlc> existing) throws IOException {
        if (!Files.isDirectory(directory)) {
            return;
        }

        try (var s = Files.list(directory)) {
            s.forEach(f -> {
                try {
                    GameDlc.fromDirectory(f)
                            // Add duplicate check, in case DLC updates were messed up by Steam
                            .filter(gameDlc -> existing.stream()
                                    .noneMatch(other -> other.getName().equals(gameDlc.getName())))
                            .ifPresent(existing::add);
                } catch (Exception e) {
                    ErrorEventFactory.fromThrowable(e).handle();
                }
            });
        }
    }

    default String getModLauncherId(GameInstallation installation, GameMod mod) {
        var rel = installation.getUserDir().relativize(mod.getModFile());
        return FilenameUtils.separatorsToUnix(rel.toString());
    }

    default String getModSavegameId(GameInstallation installation, GameMod mod) {
        return getModLauncherId(installation, mod);
    }

    default String getDlcLauncherId(GameInstallation installation, GameDlc dlc) {
        var rel = installation
                .getType()
                .getDlcPath(installation.getInstallDir())
                .getParent()
                .relativize(dlc.getInfoFilePath());
        return FilenameUtils.separatorsToUnix(rel.toString());
    }

    default String getDlcSavegameId(GameInstallation installation, GameDlc dlc) {
        return dlc.getName();
    }

    void writeLaunchConfig(Path userDir, String name, Instant lastPlayed, Path path, GameVersion version)
            throws IOException;

    default ModInfoStorageType getModInfoStorageType() {
        return ModInfoStorageType.STORES_INFO;
    }

    default DlcInfoStorageType getDlcInfoStorageType() {
        return DlcInfoStorageType.SAVEGAME_STORES_INFO;
    }

    default Path getSteamSpecificFile(Path p) {
        return p.resolve("steam_appid.txt");
    }

    default Path getLauncherDataPath(Path p) {
        return p;
    }

    default Path getWindowsStoreLauncherDataPath(Path p) {
        return getLauncherDataPath(p);
    }

    Path getLocalisationsDirectory();

    Path getIcon(Path p);

    default Path getWindowsStoreIcon(Path p) {
        return p.resolve("Square150x150Logo.scale-100.png");
    }

    default Path getModBasePath(Path p) {
        return p;
    }

    default Optional<Path> getLegacyLauncherExecutable(Path p) {
        return Optional.empty();
    }

    default Optional<String> debugModeSwitch() {
        return Optional.empty();
    }

    default String getCompatibleSavegameName(String name) {
        return FileSystemHelper.getFileSystemCompatibleName(name);
    }

    public List<String> getEnabledMods(Path dir, Path userDir) throws Exception;

    public List<String> getDisabledDlcs(Path dir, Path userDir) throws Exception;

    public void writeModAndDlcLoadFile(GameInstallation installation, List<GameMod> mods, List<GameDlc> dlcs)
            throws Exception;

    public List<GameMod> loadMods(GameInstallation installation) throws IOException;

    default Path determineUserDir(Path p, String name) throws IOException {
        var userDirFile = p.resolve("userdir.txt");
        if (Files.exists(userDirFile)) {
            var s = Files.readString(userDirFile).trim();
            if (!s.isEmpty()) {
                return Path.of(s);
            }
        }

        return FileSystemHelper.getParadoxDocumentsPath()
                .resolve("Paradox Interactive")
                .resolve(name);
    }

    abstract class StandardInstallType implements GameInstallType {

        private final String executableName;

        public StandardInstallType(String executableName) {
            this.executableName = executableName;
        }

        @Override
        public Path getExecutable(Path p) {
            switch (OsType.ofLocal()) {
                case OsType.Windows ignored -> {
                    return p.resolve(executableName + ".exe");
                }
                case OsType.Linux ignored -> {
                    return p.resolve(executableName);
                }
                case OsType.MacOs ignored -> {
                    var exec = p.resolve(p.resolve(executableName + ".app")
                            .resolve("Contents")
                            .resolve("MacOS")
                            .resolve(Path.of(executableName).getFileName()));
                    if (Files.exists(exec)) {
                        return exec;
                    }

                    var alt = p.resolve(p.resolve(executableName + ".app")
                            .resolve("Contents")
                            .resolve("MacOS")
                            .resolve("load"));
                    if (Files.exists(alt)) {
                        return alt;
                    }

                    return exec;
                }
            }
        }

        @Override
        public Path getProtonExecutable(Path p) {
            return p.resolve(executableName + ".exe");
        }

        @Override
        public String getProtonExecutableName() {
            return executableName.replace("/", "\\\\") + ".exe";
        }

        @Override
        public Optional<GameLanguage> determineLanguage(Path dir, Path userDir) throws Exception {
            var sf = userDir.resolve("settings.txt");
            if (!Files.exists(sf)) {
                return Optional.empty();
            }

            var node = TextFormatParser.text().parse(sf);
            var langId = node.getNodeForKeyIfExistent("language")
                    .map(Node::getString)
                    .orElse(null);
            return Optional.ofNullable(GameLanguage.byId(langId));
        }

        public List<String> getEnabledMods(Path dir, Path userDir) throws Exception {
            var file = userDir.resolve("dlc_load.json");
            if (!Files.exists(file)) {
                return List.of();
            }

            var node = JacksonMapper.getDefault().readTree(file.toFile());
            if (node.get("enabled_mods") == null) {
                return List.of();
            }

            return StreamSupport.stream(node.required("enabled_mods").spliterator(), false)
                    .map(n -> n.stringValue())
                    .collect(Collectors.toList());
        }

        public List<String> getDisabledDlcs(Path dir, Path userDir) throws Exception {
            var file = userDir.resolve("dlc_load.json");
            if (!Files.exists(file)) {
                return List.of();
            }

            var node = JacksonMapper.getDefault().readTree(file.toFile());
            if (node.get("disabled_dlcs") == null) {
                return List.of();
            }

            return StreamSupport.stream(node.required("disabled_dlcs").spliterator(), false)
                    .map(n -> n.stringValue())
                    .collect(Collectors.toList());
        }

        public void writeModAndDlcLoadFile(GameInstallation installation, List<GameMod> mods, List<GameDlc> dlcs)
                throws Exception {
            var file = installation.getUserDir().resolve("dlc_load.json");
            ObjectNode n = JsonNodeFactory.instance.objectNode();

            var modsToUse = (getModInfoStorageType() == ModInfoStorageType.SAVEGAME_DOESNT_STORE_INFO
                    ? installation.queryEnabledMods()
                    : mods);
            n.putArray("enabled_mods")
                    .addAll(modsToUse.stream()
                            .map(d -> FilenameUtils.separatorsToUnix(installation
                                    .getUserDir()
                                    .relativize(d.getModFile())
                                    .toString()))
                            .map(JsonNodeFactory.instance::stringNode)
                            .toList());

            var availableDlcs = installation.getDlcs();
            var currentlyDisabledDlcs = installation.queryDisabledDlcs();
            var dlcsToDisable = switch (getDlcInfoStorageType()) {
                case SAVEGAME_STORES_INFO ->
                    availableDlcs.stream()
                            .filter(gameDlc -> (gameDlc.isAffectsCompatibility() && !dlcs.contains(gameDlc))
                                    || (!gameDlc.isAffectsCompatibility() && currentlyDisabledDlcs.contains(gameDlc)))
                            .toList();
                case SAVEGAME_DOESNT_STORE_INFO -> currentlyDisabledDlcs;
            };
            n.putArray("disabled_dlcs")
                    .addAll(dlcsToDisable.stream()
                            .map(d -> getDlcLauncherId(installation, d))
                            .map(JsonNodeFactory.instance::stringNode)
                            .toList());
            JacksonMapper.getDefault().writeValue(file.toFile(), n);
        }

        public List<GameMod> loadMods(GameInstallation installation) throws IOException {
            if (!Files.isDirectory(installation.getUserDir().resolve("mod"))) {
                return List.of();
            }

            var mods = new ArrayList<GameMod>();
            try (var list = Files.list(installation.getUserDir().resolve("mod"))) {
                list.forEach(f -> {
                    GameMod.fromFile(f).ifPresent(m -> {
                        mods.add(m);

                        var ex = m.getAbsoluteContentPath(installation.getUserDir())
                                .map(Files::exists)
                                .orElse(null);
                        TrackEvent.debug("Found mod " + m.getName().orElse("<no name>") + " at "
                                + m.getModFile().toString() + ". Content exists: " + ex + ". Legacy: "
                                + m.isLegacyArchive());
                    });
                });
            }
            return mods;
        }
    }
}
