package com.crschnick.pdxu.app.util;

import com.crschnick.pdxu.app.installation.Game;
import com.crschnick.pdxu.app.savegame.SavegameContext;
import com.crschnick.pdxu.app.savegame.SavegameEntry;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;

/**
 * Implements the pdx.tools import handshake:
 * <p>
 * 1. We open https://pdx.tools/import#port=PORT&token=TOKEN in the browser.
 * 2. Once the user accepts the prompt, pdx.tools opens http://127.0.0.1:PORT/TOKEN/ in a new window.
 * 3. That page, which is served by us, offers the savegames via postMessage to its opener
 * and fetches the requested savegame files from our local server to pass them on.
 */
public class PdxToolsHelper {

    private static final String PDX_TOOLS = "https://pdx.tools";
    private static final Set<Game> SUPPORTED_GAMES = Set.of(Game.EU4, Game.EU5, Game.CK3, Game.HOI4, Game.VIC3);
    private static final String TOKEN_CHARS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final int TOKEN_LENGTH = 32;

    private static final String PAGE = """
            <!DOCTYPE html>
            <html>
            <head>
            <meta charset="utf-8">
            <title>Pdx-Unlimiter</title>
            </head>
            <body>
            <p id="status">Transferring savegames to pdx.tools ...</p>
            <script>
            const PDX_TOOLS = "%s";
            const saves = %s;
            const pdxTools = window.opener;
            const status = document.getElementById("status");
            if (!pdxTools) {
              status.textContent = "This page has to be opened by pdx.tools. Please start the upload from the Pdx-Unlimiter again.";
            } else {
              window.addEventListener("message", async (event) => {
                if (event.source !== pdxTools || event.origin !== PDX_TOOLS) return;
                const { type, index } = event.data;
                if (type === "pdx-tools:request") {
                  try {
                    const response = await fetch(`saves/${index}`);
                    if (!response.ok) throw new Error(`HTTP ${response.status}`);
                    const save = await response.blob();
                    pdxTools.postMessage({ type: "pdx-tools:save", index, save }, PDX_TOOLS);
                  } catch (e) {
                    status.textContent = "Unable to read savegame from the Pdx-Unlimiter: " + e;
                  }
                } else if (type === "pdx-tools:done" || type === "pdx-tools:failed") {
                  try {
                    await fetch("done", { method: "POST" });
                  } catch (e) {}
                  window.close();
                }
              });
              pdxTools.postMessage({ type: "pdx-tools:offer", version: 1, saves }, PDX_TOOLS);
            }
            </script>
            </body>
            </html>
            """;

    private record Session(String token, List<String> names, List<Path> files) {}

    private static HttpServer server;
    private static volatile Session session;

    public static boolean shouldShowButton(SavegameContext<?, ?> context) {
        return SUPPORTED_GAMES.contains(context.getGame());
    }

    public static synchronized void upload(List<? extends SavegameEntry<?, ?>> entries) throws IOException {
        // Send the latest savegame first, as pdx.tools uses it as the main savegame
        var sorted = entries.stream()
                .sorted(Comparator.comparing((SavegameEntry<?, ?> e) -> e.getDate())
                        .reversed())
                .toList();

        var names = new ArrayList<String>();
        var files = new ArrayList<Path>();
        for (var e : sorted) {
            var storage = SavegameContext.getContext(e).getStorage();
            var file = storage.getSavegameFile(e);
            if (!Files.exists(file)) {
                continue;
            }

            names.add(storage.getValidOutputFileName(e, true, null).getFileName().toString());
            files.add(file);
        }
        if (files.isEmpty()) {
            return;
        }

        startServer();
        // Any previous session is invalidated by this
        var s = new Session(generateToken(), names, files);
        session = s;
        Hyperlinks.open(
                PDX_TOOLS + "/import#port=" + server.getAddress().getPort() + "&token=" + s.token());
    }

    public static synchronized void reset() {
        session = null;
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    private static String generateToken() {
        var random = new SecureRandom();
        var sb = new StringBuilder(TOKEN_LENGTH);
        for (int i = 0; i < TOKEN_LENGTH; i++) {
            sb.append(TOKEN_CHARS.charAt(random.nextInt(TOKEN_CHARS.length())));
        }
        return sb.toString();
    }

    private static void startServer() throws IOException {
        if (server != null) {
            return;
        }

        // Only listen on the loopback interface with a random free port
        var s = HttpServer.create(new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), 0), 0);
        s.createContext("/", PdxToolsHelper::handle);
        s.setExecutor(Executors.newCachedThreadPool(r -> {
            var t = new Thread(r, "pdx.tools upload");
            t.setDaemon(true);
            return t;
        }));
        s.start();
        server = s;
    }

    private static void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            var s = session;
            var path = exchange.getRequestURI().getPath();
            var prefix = s != null ? "/" + s.token() + "/" : null;
            if (s == null || !path.startsWith(prefix)) {
                respond(exchange, 404, "text/plain", new byte[0]);
                return;
            }

            var sub = path.substring(prefix.length());
            var method = exchange.getRequestMethod();
            if (sub.isEmpty() && method.equals("GET")) {
                var page = PAGE.formatted(PDX_TOOLS, createSavesJson(s));
                respond(exchange, 200, "text/html; charset=utf-8", page.getBytes(StandardCharsets.UTF_8));
            } else if (sub.startsWith("saves/") && method.equals("GET")) {
                int index;
                try {
                    index = Integer.parseInt(sub.substring("saves/".length()));
                } catch (NumberFormatException ex) {
                    index = -1;
                }
                if (index < 0 || index >= s.files().size() || !Files.exists(s.files().get(index))) {
                    respond(exchange, 404, "text/plain", new byte[0]);
                    return;
                }

                var file = s.files().get(index);
                exchange.getResponseHeaders().set("Content-Type", "application/octet-stream");
                exchange.getResponseHeaders().set("Cache-Control", "no-store");
                exchange.sendResponseHeaders(200, Files.size(file));
                try (var out = exchange.getResponseBody()) {
                    Files.copy(file, out);
                }
            } else if (sub.equals("done") && method.equals("POST")) {
                // The transfer is finished, so there is no need to serve the savegames any longer
                if (session == s) {
                    session = null;
                }
                respond(exchange, 204, null, new byte[0]);
            } else {
                respond(exchange, 404, "text/plain", new byte[0]);
            }
        }
    }

    private static String createSavesJson(Session s) throws IOException {
        var saves = new ArrayList<LinkedHashMap<String, Object>>();
        for (int i = 0; i < s.files().size(); i++) {
            var map = new LinkedHashMap<String, Object>();
            map.put("name", s.names().get(i));
            map.put("size", Files.exists(s.files().get(i)) ? Files.size(s.files().get(i)) : 0);
            saves.add(map);
        }
        // Prevent names from being able to terminate the script tag
        return JacksonMapper.getDefault().writeValueAsString(saves).replace("<", "\\u003c");
    }

    private static void respond(HttpExchange exchange, int code, String contentType, byte[] body) throws IOException {
        if (contentType != null) {
            exchange.getResponseHeaders().set("Content-Type", contentType);
        }
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(code, body.length == 0 ? -1 : body.length);
        if (body.length > 0) {
            try (var out = exchange.getResponseBody()) {
                out.write(body);
            }
        }
    }
}
