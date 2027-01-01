package com.crschnick.pdxu.app.gui.game;

import com.crschnick.pdxu.app.info.SavegameInfo;
import com.crschnick.pdxu.app.installation.Game;
import com.crschnick.pdxu.app.installation.GameCacheManager;
import com.crschnick.pdxu.app.installation.GameFileContext;
import com.crschnick.pdxu.app.installation.GameInstallation;
import com.crschnick.pdxu.app.issue.ErrorEventFactory;
import com.crschnick.pdxu.app.util.CascadeDirectoryHelper;
import com.crschnick.pdxu.app.util.ImageHelper;
import com.crschnick.pdxu.io.node.ArrayNode;
import com.crschnick.pdxu.io.node.Node;
import com.crschnick.pdxu.io.node.NodeEnvironment;
import com.crschnick.pdxu.io.parser.TextFormatParser;
import com.crschnick.pdxu.model.GameColor;
import com.crschnick.pdxu.model.coa.CoatOfArms;
import com.crschnick.pdxu.model.imperator.ImperatorTag;

import javafx.scene.image.Image;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.crschnick.pdxu.app.util.ColorHelper.fromGameColor;

public class ImperatorCoatOfArmsCache extends GameCacheManager.Cache {

    private static final int IMG_SIZE = 120;

    static Map<String, javafx.scene.paint.Color> getPredefinedColors(GameFileContext ctx) {
        var cache = GameCacheManager.getInstance().get(ImperatorCoatOfArmsCache.class);
        if (cache.colorsLoaded) {
            return cache.colors;
        }

        cache.colorsLoaded = true;
        Consumer<Path> loader = path -> {
            try {
                Node node = TextFormatParser.text().parse(path);
                node.getNodeForKeyIfExistent("colors").ifPresent(n -> {
                    n.forEach((k, v) -> {
                        try {
                            if (v.isArray()) {
                                cache.colors.put(k, fromGameColor(GameColor.fromRgbArray(v)));
                            } else if (v.isTagged()) {
                                cache.colors.put(k, fromGameColor(GameColor.fromColorNode(v)));
                            }
                        } catch (Exception ignored) {
                        }
                    });
                });
            } catch (Exception ex) {
                ErrorEventFactory.fromThrowable(ex).handle();
            }
        };

        // Load the engine defaults first, so that game and mod colors take precedence
        var jominiColors = GameInstallation.ALL
                .get(Game.IMPERATOR)
                .getInstallDir()
                .resolve("jomini/common/named_colors/default_colors.txt");
        if (Files.exists(jominiColors)) {
            loader.accept(jominiColors);
        }
        CascadeDirectoryHelper.traverseDirectory(Path.of("common").resolve("named_colors"), ctx, loader);

        return cache.colors;
    }

    private static ArrayNode getCoatOfArmsNode(GameFileContext context) {
        var cache = GameCacheManager.getInstance().get(ImperatorCoatOfArmsCache.class);
        if (cache.coatOfArmsNode == null) {
            cache.coatOfArmsNode = Vic3TagRenderer.loadCoatOfArmsNode(new NodeEnvironment(Map.of()), context);
        }
        return cache.coatOfArmsNode;
    }

    public static Optional<Image> tagFlag(SavegameInfo<ImperatorTag> info, ImperatorTag tag) {
        var context = GameFileContext.fromData(info.getData());
        var allNode = getCoatOfArmsNode(context);
        // Mods can redefine existing flags in additional files, in which case the last definition is used
        var flagNode = Optional.ofNullable(tag.getFlag())
                .map(allNode::getNodesForKey)
                .filter(found -> !found.isEmpty())
                .map(List::getLast)
                .filter(Node::isArray)
                .map(Node::getArrayNode);

        // Flags of countries that are formed during the game are generated randomly from templates.
        // As these can't be reproduced, show a simple flag in the country colors instead.
        var key = flagNode.isPresent() ? tag.getFlag() : getColorFlagKey(tag);
        var cache = GameCacheManager.getInstance().get(ImperatorCoatOfArmsCache.class);
        var cachedImg = cache.flags.get(key);
        if (cachedImg != null) {
            return Optional.of(cachedImg);
        }

        var coaNode = flagNode.or(() -> createColorFlagNode(tag));
        if (coaNode.isEmpty()) {
            return Optional.empty();
        }

        try {
            var coa = Vic3TagRenderer.parseCoatOfArms(coaNode.get(), allNode);
            var img = ImageHelper.toFXImage(renderBanner(coa, context));
            cache.flags.put(key, img);
            return Optional.of(img);
        } catch (Exception ex) {
            ErrorEventFactory.fromThrowable(ex).handle();
            return Optional.empty();
        }
    }

    private static String getColorFlagKey(ImperatorTag tag) {
        // Country ids are not unique across campaigns, so identify the flag by what is actually rendered
        return "#"
                + Stream.ofNullable(tag.getColors())
                        .flatMap(List::stream)
                        .map(c -> c.getType().getId() + " " + String.join(" ", c.getValues()))
                        .collect(Collectors.joining(","));
    }

    private static Optional<ArrayNode> createColorFlagNode(ImperatorTag tag) {
        if (tag.getColors() == null || tag.getColors().size() < 3) {
            return Optional.empty();
        }

        var builder = new StringBuilder("pattern = \"pattern_tricolor_vertical_01.tga\"\n");
        for (int i = 0; i < 3; i++) {
            var color = tag.getColors().get(i);
            // The renderer accepts inline colors in the form of rgb { r g b }
            builder.append("color")
                    .append(i + 1)
                    .append(" = \"")
                    .append(color.getType().getId())
                    .append(" { ")
                    .append(String.join(" ", color.getValues()))
                    .append(" }\"\n");
        }

        try {
            return Optional.of(TextFormatParser.text()
                    .parse("flag", builder.toString().getBytes(StandardCharsets.UTF_8), 0));
        } catch (Exception ex) {
            ErrorEventFactory.fromThrowable(ex).handle();
            return Optional.empty();
        }
    }

    /**
     * Renders a flag as a cloth banner, as shown on the map in the game.
     */
    private static BufferedImage renderBanner(CoatOfArms coa, GameFileContext context) {
        var flag = CoatOfArmsRenderer.IMPERATOR.renderImage(coa, context, IMG_SIZE, IMG_SIZE);
        if (GameImage.IMPERATOR_FLAG_AREA == ImageHelper.DEFAULT_IMAGE
                || GameImage.IMPERATOR_FLAG_OVERLAY == ImageHelper.DEFAULT_IMAGE
                || GameImage.IMPERATOR_FLAG_SHADOW == ImageHelper.DEFAULT_IMAGE) {
            return flag;
        }

        CoatOfArmsRenderer.IMPERATOR.applyMask(flag, GameImage.IMPERATOR_FLAG_AREA);
        CoatOfArmsRenderer.IMPERATOR.applyMask(flag, GameImage.IMPERATOR_FLAG_OVERLAY);
        // The cloth overlay is mostly grey, so compensate for the darkening
        CoatOfArmsRenderer.IMPERATOR.brighten(flag, 1.35);

        var banner = new BufferedImage(IMG_SIZE, IMG_SIZE, BufferedImage.TYPE_INT_ARGB);
        var g = banner.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(ImageHelper.fromFXImage(GameImage.IMPERATOR_FLAG_SHADOW), 0, 0, IMG_SIZE, IMG_SIZE, null);
        g.drawImage(flag, 0, 0, null);
        g.dispose();
        return banner;
    }

    private boolean colorsLoaded;
    private final Map<String, javafx.scene.paint.Color> colors = new ConcurrentHashMap<>();
    private final Map<String, Image> flags = new ConcurrentHashMap<>();
    private ArrayNode coatOfArmsNode;

    public ImperatorCoatOfArmsCache() {
        super(GameCacheManager.Scope.SAVEGAME_CAMPAIGN_SPECIFIC);
    }
}
