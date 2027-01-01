package com.crschnick.pdxu.app.savegame;

import com.crschnick.pdxu.app.core.AppI18n;
import com.crschnick.pdxu.app.core.IntegrityManager;
import com.crschnick.pdxu.app.gui.game.GameGuiFactory;
import com.crschnick.pdxu.app.gui.game.GameImage;
import com.crschnick.pdxu.app.info.SavegameInfo;
import com.crschnick.pdxu.app.info.ck2.Ck2SavegameInfo;
import com.crschnick.pdxu.app.info.ck3.Ck3SavegameInfo;
import com.crschnick.pdxu.app.info.eu4.Eu4SavegameInfo;
import com.crschnick.pdxu.app.info.eu5.Eu5SavegameInfo;
import com.crschnick.pdxu.app.info.hoi4.Hoi4Names;
import com.crschnick.pdxu.app.info.hoi4.Hoi4SavegameInfo;
import com.crschnick.pdxu.app.info.imperator.ImperatorSavegameInfo;
import com.crschnick.pdxu.app.info.stellaris.StellarisSavegameInfo;
import com.crschnick.pdxu.app.info.vic2.Vic2SavegameInfo;
import com.crschnick.pdxu.app.info.vic3.Vic3SavegameInfo;
import com.crschnick.pdxu.app.installation.Game;
import com.crschnick.pdxu.app.installation.GameLocalisation;
import com.crschnick.pdxu.app.issue.ErrorEventFactory;
import com.crschnick.pdxu.app.issue.TrackEvent;
import com.crschnick.pdxu.app.prefs.AppPrefs;
import com.crschnick.pdxu.app.util.ConfigHelper;
import com.crschnick.pdxu.app.util.ImageHelper;
import com.crschnick.pdxu.app.util.JacksonMapper;
import com.crschnick.pdxu.app.util.RakalyHelper;
import com.crschnick.pdxu.io.savegame.SavegameContent;
import com.crschnick.pdxu.io.savegame.SavegameFormatException;
import com.crschnick.pdxu.io.savegame.SavegameParseResult;
import com.crschnick.pdxu.io.savegame.SavegameType;
import com.crschnick.pdxu.model.GameDate;
import com.crschnick.pdxu.model.GameDateType;

import javafx.collections.FXCollections;
import javafx.collections.ObservableSet;
import javafx.scene.image.Image;

import org.apache.commons.collections4.BidiMap;
import org.apache.commons.collections4.bidimap.DualHashBidiMap;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.function.FailableBiFunction;
import org.apache.commons.lang3.function.FailableConsumer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.StringNode;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

public abstract class SavegameStorage<T, I extends SavegameInfo<T>> {

    public static final BidiMap<Game, SavegameStorage<?, ?>> ALL = new DualHashBidiMap<>();
    private final Class<I> infoClass;
    private final FailableBiFunction<SavegameContent, Boolean, I, Throwable> infoFactory;
    private final String name;
    private final GameDateType dateType;
    private final Path path;
    private final SavegameType type;
    private final ObservableSet<SavegameCampaign<T, I>> collections =
            FXCollections.observableSet(ConcurrentHashMap.newKeySet());
    // Last campaign file contents written to disk, used to skip unchanged campaigns
    private final Map<UUID, JsonNode> writtenCampaignNodes = new HashMap<>();
    // Lookup indices, kept in sync with the campaign contents
    private final Map<UUID, SavegameCampaign<T, I>> entryCampaigns = new ConcurrentHashMap<>();
    private final Map<String, SavegameEntry<T, I>> contentChecksumEntries = new HashMap<>();
    private final Map<String, SavegameEntry<T, I>> sourceFileChecksumEntries = new ConcurrentHashMap<>();
    private boolean loadFailed;

    public SavegameStorage(String name, GameDateType dateType, SavegameType type, Class<I> infoClass) {
        this.infoFactory = (content, melted) -> {
            try {
                var created = (I)
                        infoClass.getDeclaredConstructor(SavegameContent.class).newInstance(content);
                created.getData().setBinary(melted);
                return created;
            } catch (InvocationTargetException ex) {
                throw ex.getCause();
            }
        };
        this.name = name;
        this.type = type;
        this.dateType = dateType;
        this.path = AppPrefs.get().storageDirectory().getValue().resolve(name);
        this.infoClass = infoClass;
    }

    @SuppressWarnings("unchecked")
    public static <T, I extends SavegameInfo<T>> SavegameStorage<T, I> get(Game g) {
        return (SavegameStorage<T, I>) ALL.get(g);
    }

    @SuppressWarnings("unchecked")
    public static <T, I extends SavegameInfo<T>> SavegameStorage<T, I> get(SavegameType type) {
        var found = ALL.entrySet().stream()
                .filter(entry -> entry.getValue().type.equals(type))
                .findAny();
        return (SavegameStorage<T, I>) found.map(Map.Entry::getValue).orElse(null);
    }

    public static void init() {
        ALL.put(Game.EU4, new SavegameStorage<>("eu4", GameDateType.EU4, SavegameType.EU4, Eu4SavegameInfo.class) {
            @Override
            protected String getDefaultCampaignName(Eu4SavegameInfo info) {
                var tag = info.getData().getTag();
                if (tag.isCustom()) {
                    return tag.getName();
                }

                return GameLocalisation.getLocalisedValue(tag.getTag(), info);
            }
        });
        ALL.put(Game.HOI4, new SavegameStorage<>("hoi4", GameDateType.HOI4, SavegameType.HOI4, Hoi4SavegameInfo.class) {
            @Override
            protected String getDefaultCampaignName(Hoi4SavegameInfo info) {
                if (info.getData().isObserver()) {
                    return "Observer";
                }

                var tag = info.getData().getTag();
                return Hoi4Names.getCountryName(
                        info.getData(),
                        tag.getTag(),
                        tag.getIdeology(),
                        info.getData().hoi4().getCosmeticTag());
            }
        });
        ALL.put(Game.CK3, new SavegameStorage<>("ck3", GameDateType.CK3, SavegameType.CK3, Ck3SavegameInfo.class) {
            @Override
            protected String getDefaultCampaignName(Ck3SavegameInfo info) {
                if (info.getData().isObserver()) {
                    return "Observer";
                }

                if (!info.getData().hasOnePlayerTag()) {
                    return "Unknown";
                }

                return info.getData().getTag().getName();
            }
        });
        ALL.put(Game.VIC3, new SavegameStorage<>("vic3", GameDateType.VIC3, SavegameType.VIC3, Vic3SavegameInfo.class) {
            @Override
            protected String getDefaultCampaignName(Vic3SavegameInfo info) {
                if (info.getData().isObserver()) {
                    return "Observer";
                }

                if (!info.getData().hasOnePlayerTag()) {
                    return "Unknown";
                }

                return info.getData().vic3().getCampaignName();
            }
        });
        ALL.put(
                Game.STELLARIS,
                new SavegameStorage<>(
                        "stellaris", GameDateType.STELLARIS, SavegameType.STELLARIS, StellarisSavegameInfo.class) {
                    @Override
                    protected String getDefaultCampaignName(StellarisSavegameInfo info) {
                        return info.getData().getTag().getName();
                    }
                });
        ALL.put(Game.CK2, new SavegameStorage<>("ck2", GameDateType.CK2, SavegameType.CK2, Ck2SavegameInfo.class) {
            @Override
            protected String getDefaultCampaignName(Ck2SavegameInfo info) {
                return info.getData().getTag().getRulerName();
            }
        });
        ALL.put(Game.VIC2, new SavegameStorage<>("vic2", GameDateType.VIC2, SavegameType.VIC2, Vic2SavegameInfo.class) {
            @Override
            protected String getDefaultCampaignName(Vic2SavegameInfo info) {
                var tag = info.getData().getTag().getTagId();
                var government = info.getData().vic2().getGovernment();
                var name = GameLocalisation.getLocalisedValue(tag, info);
                if (government != null) {
                    var key = tag + "_" + government;
                    var governmentName = GameLocalisation.getLocalisedValue(key, info);
                    if (!governmentName.equals(key)) {
                        name = governmentName;
                    }
                }

                var region = info.getData().vic2().getDomainRegion();
                return region != null ? name.replace("$REGION$", region) : name;
            }
        });
        ALL.put(Game.EU5, new SavegameStorage<>("eu5", GameDateType.EU5, SavegameType.EU5, Eu5SavegameInfo.class) {
            @Override
            protected String getDefaultCampaignName(Eu5SavegameInfo info) {
                return info.getData().eu5().getName();
            }
        });
        ALL.put(
                Game.IMPERATOR,
                new SavegameStorage<>(
                        "imperator", GameDateType.EU4, SavegameType.IMPERATOR, ImperatorSavegameInfo.class) {
                    @Override
                    protected String getDefaultCampaignName(ImperatorSavegameInfo info) {
                        return info.getData().imperator().getCountryName();
                    }
                });

        for (SavegameStorage<?, ?> s : ALL.values()) {
            try {
                s.loadData();
            } catch (Exception e) {
                s.loadFailed = true;
                ErrorEventFactory.fromThrowable(e).handle();
            }
        }
    }

    public static void reset() {
        for (SavegameStorage<?, ?> s : ALL.values()) {
            s.saveData();
        }
        ALL.clear();
    }

    private synchronized void loadData() throws Exception {
        Files.createDirectories(getSavegameDataDirectory());

        JsonNode node;
        if (Files.exists(getDataFile())) {
            node = ConfigHelper.readConfig(getDataFile(), true);
        } else {
            return;
        }

        {
            JsonNode c = node.get("campaigns");
            if (c == null) {
                c = JsonNodeFactory.instance.objectNode();
            }
            for (int i = 0; i < c.size(); i++) {
                String name = c.get(i).required("name").stringValue();
                GameDate date = dateType.fromString(c.get(i).required("date").stringValue());
                UUID id = UUID.fromString(c.get(i).required("uuid").stringValue());
                if (!Files.isDirectory(getSavegameDataDirectory().resolve(id.toString()))) {
                    continue;
                }

                Instant lastDate = Instant.parse(c.get(i).required("lastPlayed").stringValue());
                Image image = ImageHelper.loadImage(
                        getSavegameDataDirectory().resolve(id.toString()).resolve("campaign.png"));
                collections.add(new SavegameCampaign<>(lastDate, name, id, date, image));
            }
        }

        {
            // Legacy support, can be missing
            JsonNode f = Optional.ofNullable(node.get("folders")).orElse(JsonNodeFactory.instance.arrayNode());
            for (int i = 0; i < f.size(); i++) {
                String name = f.get(i).required("name").stringValue();
                UUID id = UUID.fromString(f.get(i).required("uuid").stringValue());
                if (!Files.isDirectory(getSavegameDataDirectory().resolve(id.toString()))) {
                    continue;
                }

                Instant lastDate = Instant.parse(f.get(i).required("lastPlayed").stringValue());
                collections.add(
                        new SavegameCampaign<>(lastDate, name, id, GameDate.zero(dateType), ImageHelper.DEFAULT_IMAGE));
            }
        }

        for (SavegameCampaign<T, I> collection : collections) {
            var campaignFile = getSavegameDataDirectory()
                    .resolve(collection.getUuid().toString())
                    .resolve("campaign.json");
            var folderFile = getSavegameDataDirectory()
                    .resolve(collection.getUuid().toString())
                    .resolve("folder.json");
            var colFile = Files.exists(campaignFile) ? campaignFile : folderFile;

            // Campaign file might not exist even though the directory exists. Do not fail in this case
            if (!Files.exists(colFile)) {
                continue;
            }

            JsonNode campaignNode = ConfigHelper.readConfig(colFile, false);
            var e = campaignNode.get("entries");
            if (e == null) {
                e = JsonNodeFactory.instance.objectNode();
            }
            StreamSupport.stream(e.spliterator(), false).forEach(entryNode -> {
                UUID eId = UUID.fromString(entryNode.required("uuid").stringValue());
                String name = Optional.ofNullable(entryNode.get("name"))
                        .map(n -> n.stringValue())
                        .orElse(null);
                GameDate date = dateType.fromString(entryNode.required("date").stringValue());
                String checksum = entryNode.required("checksum").stringValue();
                SavegameNotes notes = SavegameNotes.fromNode(entryNode.get("notes"));
                List<String> sourceFileChecksums = Optional.ofNullable(entryNode.get("sourceFileChecksums"))
                        .map(n -> StreamSupport.stream(n.spliterator(), false)
                                .map(v -> v.stringValue())
                                .collect(Collectors.toList()))
                        .orElse(List.of());
                addEntry(collection, new SavegameEntry<>(name, eId, checksum, date, notes, sourceFileChecksums));
            });
        }
    }

    private synchronized void saveData() {
        if (loadFailed) {
            return;
        }

        ObjectNode n = JsonNodeFactory.instance.objectNode();

        ArrayNode c = n.putArray("campaigns");
        getCollections().forEach(col -> {
            ObjectNode campaignFileNode = JsonNodeFactory.instance.objectNode();
            ArrayNode entries = campaignFileNode.putArray("entries");
            col.getSavegames().stream()
                    .map(entry -> JsonNodeFactory.instance
                            .objectNode()
                            .put("name", entry.getName())
                            .put("date", entry.getDate().toString())
                            .put("checksum", entry.getContentChecksum())
                            .put("uuid", entry.getUuid().toString())
                            .<ObjectNode>set(
                                    "sourceFileChecksums",
                                    JsonNodeFactory.instance
                                            .arrayNode()
                                            .addAll(entry.getSourceFileChecksums().stream()
                                                    .map(StringNode::new)
                                                    .collect(Collectors.toList())))
                            .<ObjectNode>set("notes", SavegameNotes.toNode(entry.getNotes())))
                    .forEach(entries::add);

            if (!campaignFileNode.equals(writtenCampaignNodes.get(col.getUuid()))) {
                var written = ConfigHelper.writeConfig(
                        getSavegameDataDirectory()
                                .resolve(col.getUuid().toString())
                                .resolve("campaign.json"),
                        campaignFileNode);
                if (written) {
                    writtenCampaignNodes.put(col.getUuid(), campaignFileNode);
                }
            }

            ObjectNode campaignNode = JsonNodeFactory.instance
                    .objectNode()
                    .put("name", col.getName())
                    .put("date", col.getDate().toString())
                    .put("lastPlayed", col.getLastPlayed().toString())
                    .put("uuid", col.getUuid().toString());
            c.add(campaignNode);
        });

        ConfigHelper.writeConfig(getDataFile(), n);
    }

    private synchronized void addNewEntryToCampaign(
            UUID campainUuid,
            UUID entryUuid,
            String checksum,
            I info,
            String name,
            String sourceFileChecksum,
            String defaultCampaignName) {
        SavegameEntry<T, I> e = new SavegameEntry<>(
                name != null ? name : getDefaultEntryName(info),
                entryUuid,
                checksum,
                info.getData().getDate(),
                SavegameNotes.empty(),
                sourceFileChecksum != null ? List.of(sourceFileChecksum) : List.of());
        if (this.getSavegameCampaign(campainUuid).isEmpty()) {
            TrackEvent.debug("Adding new campaign " + getDefaultCampaignName(info));
            var game = ALL.inverseBidiMap().get(this);
            // The gui might not have loaded the images for this game yet
            GameImage.ensureGameImagesLoaded(game);
            var img = GameGuiFactory.<T, I>get(game).tagImage(info, info.getData().getTag());
            SavegameCampaign<T, I> newCampaign = new SavegameCampaign<>(
                    Instant.now(),
                    defaultCampaignName != null ? defaultCampaignName : getDefaultCampaignName(info),
                    campainUuid,
                    e.getDate(),
                    img);
            this.collections.add(newCampaign);

            // Campaign images don't change afterwards, so they only have to be written once
            var imgFile =
                    getSavegameDataDirectory().resolve(campainUuid.toString()).resolve("campaign.png");
            try {
                ImageHelper.writePng(img, imgFile);
            } catch (IOException ex) {
                ErrorEventFactory.fromThrowable("Couldn't write image " + imgFile, ex)
                        .expected()
                        .omit()
                        .handle();
            }
        }

        SavegameCampaign<T, I> c = this.getSavegameCampaign(campainUuid).get();
        TrackEvent.debug("Adding new entry " + e.getName());
        addEntry(c, e);
        deleteExcessEntries(c, e);
    }

    private void deleteExcessEntries(SavegameCampaign<T, I> c, SavegameEntry<T, I> added) {
        if (!AppPrefs.get().enableMaxCampaignSaves().getValue()) {
            return;
        }

        var max = Math.max(1, AppPrefs.get().maxCampaignSaves().getValue());
        var excess = c.getSavegames().size() - max;
        if (excess <= 0) {
            return;
        }

        // Never delete the newly added entry, even if it is the oldest one
        var toDelete = c.getSavegames().stream()
                .filter(e -> e != added)
                .sorted(Comparator.comparing(SavegameEntry::getDate))
                .limit(excess)
                .toList();
        for (var e : toDelete) {
            TrackEvent.debug("Deleting excess entry " + e.getName());
            delete(e);
        }
    }

    private void addEntry(SavegameCampaign<T, I> c, SavegameEntry<T, I> e) {
        // Index first, as adding the entry to the campaign triggers listeners that look up its campaign
        indexEntry(c, e);
        c.add(e);
    }

    private void removeEntry(SavegameCampaign<T, I> c, SavegameEntry<T, I> e) {
        c.remove(e);
        entryCampaigns.remove(e.getUuid());
        rebuildChecksumIndices();
    }

    private void indexEntry(SavegameCampaign<T, I> c, SavegameEntry<T, I> e) {
        entryCampaigns.put(e.getUuid(), c);
        indexChecksums(e);
    }

    private void indexChecksums(SavegameEntry<T, I> e) {
        if (e.getContentChecksum() != null) {
            contentChecksumEntries.putIfAbsent(e.getContentChecksum(), e);
        }
        for (var cs : e.getSourceFileChecksums()) {
            sourceFileChecksumEntries.putIfAbsent(cs, e);
        }
    }

    private void rebuildChecksumIndices() {
        contentChecksumEntries.clear();
        sourceFileChecksumEntries.clear();
        for (var c : collections) {
            for (var e : c.getSavegames()) {
                indexChecksums(e);
            }
        }
    }

    private synchronized void addSourceFileChecksum(SavegameEntry<T, I> e, String sourceFileChecksum) {
        e.addSourceFileChecksum(sourceFileChecksum);
        sourceFileChecksumEntries.putIfAbsent(sourceFileChecksum, e);
    }

    private String getDefaultEntryName(I info) {
        return info.getData()
                .getDate()
                .toDisplayString(AppPrefs.get().language().getValue().getLocale());
    }

    protected abstract String getDefaultCampaignName(I info);

    public boolean contains(SavegameEntry<?, ?> e) {
        return entryCampaigns.containsKey(e.getUuid());
    }

    public SavegameCampaign<T, I> getSavegameCampaign(SavegameEntry<?, ?> e) {
        var campaign = entryCampaigns.get(e.getUuid());
        if (campaign == null) {
            throw new IllegalArgumentException("Could not find savegame collection for entry " + e.getName());
        }
        return campaign;
    }

    synchronized void delete(SavegameCampaign<T, I> c) {
        if (!this.collections.contains(c)) {
            return;
        }

        Path campaignPath = path.resolve(c.getUuid().toString());
        try {
            FileUtils.deleteDirectory(campaignPath.toFile());
        } catch (IOException e) {
            // Don't show the user this error. It sometimes happens when the file is
            // used by another process or even an antivirus program
            ErrorEventFactory.fromThrowable("Could not delete collection " + c.getName(), e)
                    .omit()
                    .handle();
        }

        this.collections.remove(c);
        writtenCampaignNodes.remove(c.getUuid());
        for (var e : c.getSavegames()) {
            entryCampaigns.remove(e.getUuid());
        }
        rebuildChecksumIndices();

        saveData();
    }

    synchronized void delete(SavegameEntry<T, I> e) {
        SavegameCampaign<T, I> c = getSavegameCampaign(e);
        if (!this.collections.contains(c) || !c.getSavegames().contains(e)) {
            return;
        }

        Path campaignPath = path.resolve(c.getUuid().toString());
        try {
            FileUtils.deleteDirectory(
                    campaignPath.resolve(e.getUuid().toString()).toFile());
        } catch (IOException ex) {
            // Don't show the user this error. It sometimes happens when the file is
            // used by another process or even an antivirus program
            ErrorEventFactory.fromThrowable("Could not delete entry " + e.getName(), ex)
                    .omit()
                    .handle();
        }

        removeEntry(c, e);
        if (c.getSavegames().size() == 0) {
            delete(c);
        }

        saveData();
    }

    public record ParsedSavegame(SavegameContent content, boolean melted) {}

    public ParsedSavegame parseContent(SavegameEntry<T, I> e) throws Throwable {
        var file = getSavegameFile(e);
        var melted = type.isBinary(file);
        var bytes = melted ? RakalyHelper.toEquivalentPlaintext(file) : Files.readAllBytes(file);
        return new ParsedSavegame(type.determineStructure(bytes).parse(bytes).orThrow().content, melted);
    }

    public I createInfo(ParsedSavegame parsed) throws Throwable {
        return infoFactory.apply(parsed.content(), parsed.melted());
    }

    public synchronized void loadEntry(SavegameEntry<T, I> e) {
        if (!e.canLoad()) {
            return;
        }

        var file = getSavegameFile(e);
        if (!Files.exists(file)) {
            e.fail();
            return;
        }

        if (Files.exists(getSavegameInfoFile(e))) {
            TrackEvent.debug("Info file already exists. Loading from file " + getSavegameInfoFile(e));
            try {
                e.startLoading();
                e.load(JacksonMapper.getDefault()
                        .readValue(getSavegameInfoFile(e).toFile(), infoClass));
                getSavegameCampaign(e).onSavegameLoad(e);
                return;
            } catch (Exception ex) {
                e.fail();
                ErrorEventFactory.fromThrowable(ex).handle();
            }
        }

        e.startLoading();

        SavegameParseResult result;
        boolean melted;
        try {
            byte[] bytes;
            if (type.isBinary(file)) {
                bytes = RakalyHelper.toEquivalentPlaintext(file);
                melted = true;
            } else {
                bytes = Files.readAllBytes(file);
                melted = false;
            }
            var struc = type.determineStructure(bytes);
            result = struc.parse(bytes);
        } catch (Throwable ex) {
            ErrorEventFactory.fromThrowable(ex).handle();
            e.fail();
            return;
        }

        result.visit(new SavegameParseResult.Visitor() {
            @Override
            public void success(SavegameParseResult.Success s) {
                try {
                    TrackEvent.debug("Parsing was successful. Loading info ...");
                    I info = infoFactory.apply(s.content, melted);
                    e.load(info);
                    getSavegameCampaign(e).onSavegameLoad(e);

                    // Clear old info files
                    try (var list = Files.list(getSavegameDataDirectory(e))) {
                        list.filter(p -> !p.equals(getSavegameFile(e))).forEach(p -> {
                            try {
                                TrackEvent.debug("Deleting old info file " + p);
                                Files.delete(p);
                            } catch (IOException ioException) {
                                ErrorEventFactory.fromThrowable(ioException).handle();
                            }
                        });
                    }

                    TrackEvent.debug("Writing new info to file " + getSavegameInfoFile(e));
                    JacksonMapper.getDefault().writeValue(getSavegameInfoFile(e).toFile(), info);
                } catch (Throwable ex) {
                    ErrorEventFactory.fromThrowable(ex).handle();
                    e.fail();
                }
            }

            @Override
            public void error(SavegameParseResult.Error er) {
                e.fail();
                ErrorEventFactory.fromThrowable(er.error).handle();
            }

            @Override
            public void invalid(SavegameParseResult.Invalid iv) {
                e.fail();
                ErrorEventFactory.fromMessage(iv.message).handle();
            }
        });
    }

    public Path getSavegameFile(SavegameEntry<?, ?> e) {
        return getSavegameDataDirectory(e).resolve(getSaveFileName());
    }

    public Optional<FileTime> getSavegameFileModifiedTime(SavegameCampaign<?, ?> c, SavegameEntry<?, ?> e) {
        try {
            return Optional.of(Files.getLastModifiedTime(getSavegameFile(c, e)));
        } catch (IOException ex) {
            ErrorEventFactory.fromThrowable(ex).handle();
            return Optional.empty();
        }
    }

    public Path getSavegameFile(SavegameCampaign<?, ?> c, SavegameEntry<?, ?> e) {
        return path.resolve(c.getUuid().toString())
                .resolve(e.getUuid().toString())
                .resolve(getSaveFileName());
    }

    public Path getSavegameInfoFile(SavegameEntry<T, I> e) {
        return getSavegameDataDirectory(e).resolve(getInfoFileName());
    }

    public Path getSavegameDataDirectory(SavegameEntry<?, ?> e) {
        Path campaignPath = path.resolve(getSavegameCampaign(e).getUuid().toString());
        return campaignPath.resolve(e.getUuid().toString());
    }

    public synchronized Optional<SavegameCampaign<T, I>> getSavegameCampaign(UUID uuid) {
        for (SavegameCampaign<T, I> c : collections) {
            if (c.getUuid().equals(uuid)) {
                return Optional.of(c);
            }
        }
        return Optional.empty();
    }

    public synchronized Optional<UUID> getCustomCampaignId(SavegameEntry<?, ?> e) {
        if (!e.isLoaded()) {
            return Optional.empty();
        }

        var savegameCampaignId = e.getInfo().getData().getCampaignHeuristic();
        var storageCampaignId = getSavegameCampaign(e).getUuid();
        return savegameCampaignId.equals(storageCampaignId) ? Optional.empty() : Optional.of(storageCampaignId);
    }

    public Path getValidOutputFileName(SavegameEntry<?, ?> e, boolean includeEntryName, String suffix) {
        var name = getSavegameCampaign(e).getName().trim()
                + (includeEntryName ? " (" + e.getName().trim() + ")" : "")
                + (suffix != null ? suffix : "");
        var comp = SavegameContext.getForSavegame(e)
                .getInstallType()
                .getCompatibleSavegameName(name)
                .trim();

        // Try to return valid file name
        if (comp.length() > 0) {
            try {
                return Path.of(comp + "." + type.getFileEnding());
            } catch (InvalidPathException ignored) {
            }
        }

        // Fallback
        return Path.of("invalid-name" + (suffix != null ? suffix : "") + "." + type.getFileEnding());
    }

    public void copySavegameTo(SavegameEntry<T, I> e, Path destPath) throws IOException {
        Path srcPath = getSavegameFile(e);

        FileUtils.forceMkdirParent(destPath.toFile());
        FileUtils.copyFile(srcPath.toFile(), destPath.toFile(), false);
        destPath.toFile().setLastModified(Instant.now().toEpochMilli());
    }

    public synchronized void melt(SavegameEntry<T, I> e) {
        if (e.getInfo() == null) {
            return;
        }

        var binary = e.getInfo().getData().isBinary();
        if (!binary && !e.getInfo().getData().isIronman()) {
            return;
        }

        try {
            var bytes = binary
                    ? RakalyHelper.toMeltedPlaintext(getSavegameFile(e))
                    : Files.readAllBytes(getSavegameFile(e));
            var struc = type.determineStructure(bytes);
            var succ = struc.parse(bytes).orThrow();
            var c = type.disableIronman(succ.content);
            type.generateNewCampaignIdHeuristic(c);
            var targetCollection = type.getCampaignIdHeuristic(c);
            var info = infoFactory.apply(c, false);
            var name = getSavegameCampaign(e).getName() + " (" + AppI18n.get("melted") + ")";
            // Checksum is computed from the written file, as it differs from the source content
            addEntryToCollection(targetCollection, file -> struc.write(file, c), null, info, null, name);
            saveData();
        } catch (Throwable ex) {
            ErrorEventFactory.fromThrowable(ex).handle();
        }
    }

    protected Optional<SavegameParseResult> importSavegame(
            Path file, boolean checkDuplicate, String sourceFileChecksum, UUID customCampaignId) {
        if (loadFailed) {
            return Optional.empty();
        }

        var status = importSavegameData(file, checkDuplicate, sourceFileChecksum, customCampaignId);
        saveData();
        return status;
    }

    private String getSaveFileName() {
        return "savegame." + type.getFileEnding();
    }

    private String getInfoFileName() {
        String cs =
                IntegrityManager.getInstance().getChecksum(ALL.inverseBidiMap().get(this));
        return "info_" + cs + ".json";
    }

    public synchronized void invalidateSavegameInfo(SavegameEntry<T, I> e) {
        if (Files.exists(getSavegameInfoFile(e))) {
            TrackEvent.debug("Invalidating " + getSavegameInfoFile(e));
            try {
                Files.delete(getSavegameInfoFile(e));
            } catch (Exception ex) {
                ErrorEventFactory.fromThrowable(ex).handle();
            }
        }
    }

    private String checksum(byte[] content) {
        MessageDigest d;
        try {
            d = MessageDigest.getInstance("MD5");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 missing!");
        }
        d.update(content);
        StringBuilder c = new StringBuilder();
        ByteBuffer b = ByteBuffer.wrap(d.digest());
        for (int i = 0; i < 16; i++) {
            var hex = String.format("%02x", b.get());
            c.append(hex);
        }
        return c.toString();
    }

    private Optional<SavegameParseResult> importSavegameData(
            Path file, boolean checkDuplicate, String sourceFileChecksum, UUID customCampaignId) {
        TrackEvent.debug("Parsing file " + file.toString());
        final SavegameParseResult[] result = new SavegameParseResult[1];
        String checksum;
        byte[] bytes;
        boolean melted;
        FileTime lastModified;
        try {
            bytes = Files.readAllBytes(file);
            lastModified = Files.getLastModifiedTime(file);
            checksum = checksum(bytes);
            TrackEvent.debug("Checksum is " + checksum);
            if (checkDuplicate) {
                var exists = getSavegameForChecksum(checksum);
                if (exists.isPresent()) {
                    TrackEvent.debug("Entry " + exists.get().getName() + " with checksum already in storage");
                    if (sourceFileChecksum != null) {
                        addSourceFileChecksum(exists.get(), sourceFileChecksum);
                    }
                    return Optional.empty();
                } else {
                    TrackEvent.debug("No entry with checksum found");
                }
            }

            byte[] data;
            if (type.isBinary(bytes)) {
                data = RakalyHelper.toEquivalentPlaintext(file);
                melted = true;
            } else {
                data = bytes;
                melted = false;
            }
            var struc = type.determineStructure(data);
            result[0] = struc.parse(data);
        } catch (SavegameFormatException ex) {
            return Optional.of(new SavegameParseResult.Invalid(ex.getMessage()));
        } catch (Exception ex) {
            return Optional.of(new SavegameParseResult.Error(ex));
        }

        final SavegameParseResult[] resultToReturn = new SavegameParseResult[1];
        result[0].visit(new SavegameParseResult.Visitor() {
            @Override
            public void success(SavegameParseResult.Success s) {
                TrackEvent.debug("Parsing was successful. Loading info ...");
                I info = null;
                try {
                    info = infoFactory.apply(s.content, melted);
                } catch (Throwable e) {
                    resultToReturn[0] = new SavegameParseResult.Error(e);
                    return;
                }

                var targetId = customCampaignId != null ? customCampaignId : type.getCampaignIdHeuristic(s.content);
                addEntryToCollection(
                        targetId,
                        target -> {
                            Files.write(target, bytes);
                            Files.setLastModifiedTime(target, lastModified);
                        },
                        checksum,
                        info,
                        sourceFileChecksum,
                        null);
            }

            @Override
            public void error(SavegameParseResult.Error e) {
                ErrorEventFactory.fromThrowable("An error occured during parsing", e.error)
                        .omit()
                        .handle();
                resultToReturn[0] = e;
            }

            @Override
            public void invalid(SavegameParseResult.Invalid iv) {
                ErrorEventFactory.fromMessage("Savegame is invalid: " + iv.message)
                        .discard()
                        .handle();
                resultToReturn[0] = iv;
            }
        });
        return Optional.ofNullable(resultToReturn[0]);
    }

    private void addEntryToCollection(
            UUID campaignId,
            FailableConsumer<Path, Exception> writer,
            String checksum,
            I info,
            String sourceFileChecksum,
            String defaultCampaignName) {
        TrackEvent.debug("Campaign UUID is " + campaignId.toString());

        UUID saveUuid = UUID.randomUUID();
        TrackEvent.debug("Generated savegame UUID " + saveUuid.toString());

        Path entryPath =
                getSavegameDataDirectory().resolve(campaignId.toString()).resolve(saveUuid.toString());
        try {
            FileUtils.forceMkdir(entryPath.toFile());
            var file = entryPath.resolve(getSaveFileName());
            writer.accept(file);
            if (checksum == null) {
                checksum = checksum(Files.readAllBytes(file));
            }
            JacksonMapper.getDefault()
                    .writeValue(entryPath.resolve(getInfoFileName()).toFile(), info);

            addNewEntryToCampaign(campaignId, saveUuid, checksum, info, null, sourceFileChecksum, defaultCampaignName);
        } catch (Exception e) {
            ErrorEventFactory.fromThrowable(e).handle();
        }
    }

    synchronized void createNewBranch(SavegameEntry<T, I> e) {
        if (!e.isLoaded()) {
            return;
        }

        byte[] bytes;
        String checksum;
        boolean melted = false;
        try {
            bytes = Files.readAllBytes(getSavegameFile(e));
            checksum = checksum(bytes);
            if (type.isBinary(bytes)) {
                melted = true;
                bytes = null;
                bytes = RakalyHelper.toEquivalentPlaintext(getSavegameFile(e));
            }
        } catch (Exception ex) {
            ErrorEventFactory.fromThrowable(ex).handle();
            return;
        }

        var struc = type.determineStructure(bytes);
        var r = struc.parse(bytes);
        if (r.success().isEmpty()) {
            return;
        }

        var s = r.success().get();
        var c = s.content;

        UUID targetId;
        FailableConsumer<Path, Exception> writer;
        if (!e.getInfo().getData().isBinary() && !e.getInfo().getData().isIronman()) {
            // Update savegame information itself if possible
            struc.getType().generateNewCampaignIdHeuristic(c);
            targetId = struc.getType().getCampaignIdHeuristic(c);
            writer = file -> struc.write(file, c);
        } else {
            // Use random id otherwise
            targetId = UUID.randomUUID();
            writer = file -> Files.copy(getSavegameFile(e), file);
        }

        // Generate new info
        I info;
        try {
            info = infoFactory.apply(s.content, melted);
        } catch (Throwable ex) {
            ErrorEventFactory.fromThrowable(ex).handle();
            return;
        }

        var sourceName = getSavegameCampaign(e).getName();
        var suffix = " (" + AppI18n.get("newBranch") + ")";
        var newName = sourceName.endsWith(suffix) ? sourceName : sourceName + suffix;
        addEntryToCollection(targetId, writer, checksum, info, null, newName);
        saveData();
    }

    public synchronized Optional<SavegameEntry<T, I>> getSavegameForChecksum(String cs) {
        return Optional.ofNullable(contentChecksumEntries.get(cs));
    }

    public String getEntryName(SavegameEntry<T, I> e) {
        String cn = getSavegameCampaign(e).getName();
        String en = e.getName();
        return cn + " (" + en + ")";
    }

    public synchronized Optional<SavegameEntry<T, I>> getEntryForSourceFileChecksum(String sourceFileChecksum) {
        return Optional.ofNullable(sourceFileChecksumEntries.get(sourceFileChecksum));
    }

    public boolean hasImportedSourceFile(String sourceFileChecksum) {
        return sourceFileChecksumEntries.containsKey(sourceFileChecksum);
    }

    public Path getSavegameDataDirectory() {
        return path;
    }

    public Path getDataFile() {
        return getSavegameDataDirectory().resolve("campaigns.json");
    }

    public ObservableSet<SavegameCampaign<T, I>> getCollections() {
        return collections;
    }

    public String getName() {
        return name;
    }

    public SavegameType getType() {
        return type;
    }
}
