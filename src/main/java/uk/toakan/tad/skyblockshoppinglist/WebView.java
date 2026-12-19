package uk.toakan.tad.skyblockshoppinglist;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

/**
 * Browser view: serves the shopping list, Craftable and Total on a page at {@code http://127.0.0.1:<port>/}, for a
 * second screen. Off by default. It only ever listens on the loopback address, so no other computer can open it.
 * The changes it takes are the List tab's own: add a recipe, take one off, clear the list, save it under a name,
 * load a saved list in its place and delete a saved list,
 * each through the same code as the menu, and only with this launch's random code, which only the page itself is
 * given. It never sends anything to the server.
 * Uses the JDK's built-in HTTP server (module jdk.httpserver); when the Java runtime lacks it, the view stays off
 * and says so in the log.
 */
public final class WebView {
    public static final int DEFAULT_PORT = 8765;
    private static final File CONFIG = new File(FilePathManager.MOD_DIR, "web_view.json");
    private static final String PAGE = "/assets/" + ShoppingList.MOD_ID + "/web/index.html";

    /** Saved settings. */
    private static final class Config {
        boolean enabled = false;
        int port = DEFAULT_PORT;
    }

    private static Config config = new Config();
    /** The running server, or null. Only touched under the class lock. */
    private static Object server;
    /** Why the view isn't running though it is on ("" when it runs or is off). */
    private static volatile String problem = "";
    /** Latest done / ready notices, oldest first, for the page's banners. Only touched under {@link #EVENTS}. */
    private static final java.util.ArrayDeque<WebViewData.Event> EVENTS = new java.util.ArrayDeque<>();
    private static long lastEventId = 0;
    private static final int MAX_EVENTS = 20;
    /**
     * A fresh random code each launch, held only in memory. The page gets it inside its HTML (which other websites
     * can't read) and sends it with every add; a request without it changes nothing.
     */
    private static final String TOKEN = newToken();
    private static final String TOKEN_MARK = "__SSL_TOKEN__";
    private static final int MAX_BODY = 2048;

    private WebView() {}

    public static void register() {
        Config saved = JsonFiles.read(CONFIG, Config.class);
        if (saved != null) {
            if (!validPort(saved.port)) saved.port = DEFAULT_PORT;
            config = saved;
        }
        if (config.enabled) start();
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> stop());
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
            dispatcher.register(command()));
    }

    public static synchronized boolean isEnabled() { return config.enabled; }

    public static synchronized void setEnabled(boolean enabled) {
        if (config.enabled == enabled) return;
        config.enabled = enabled;
        save();
        if (enabled) start(); else stop();
    }

    public static synchronized int getPort() { return config.port; }

    public static synchronized void setPort(int port) {
        if (!validPort(port) || port == config.port) return;
        config.port = port;
        save();
        if (config.enabled) {
            stop();
            start();
        }
    }

    /** The page's address, e.g. http://127.0.0.1:8765/ */
    public static synchronized String address() { return "http://127.0.0.1:" + config.port + "/"; }

    public static boolean isRunning() {
        synchronized (WebView.class) { return server != null; }
    }

    public static String problem() { return problem; }

    /** Keeps a done / ready notice for the page while the view runs. Never blocks; drops the oldest past 20. */
    public static void event(String kind, String title, String message) {
        if (!isRunning()) return;
        synchronized (EVENTS) {
            EVENTS.addLast(new WebViewData.Event(++lastEventId, kind, title, message));
            while (EVENTS.size() > MAX_EVENTS) EVENTS.removeFirst();
        }
    }

    static List<WebViewData.Event> events() {
        synchronized (EVENTS) {
            return List.copyOf(EVENTS);
        }
    }

    static boolean validPort(int port) { return port >= 1024 && port <= 65535; }

    private static String newToken() {
        byte[] bytes = new byte[24];
        new java.security.SecureRandom().nextBytes(bytes);
        return java.util.HexFormat.of().formatHex(bytes);
    }

    private static void save() {
        Config copy = new Config();
        copy.enabled = config.enabled;
        copy.port = config.port;
        JsonFiles.writeAsync(CONFIG, () -> copy);
    }

    private static synchronized void start() {
        if (server != null) return;
        if (!serverAvailable()) {
            problem = "this Java runtime has no built-in HTTP server (module jdk.httpserver)";
            ShoppingList.LOGGER.warn("Browser view is on but can't start: {}", problem);
            return;
        }
        try {
            server = Server.start(config.port);
            problem = "";
            ShoppingList.LOGGER.info("Browser view at {}", address());
        } catch (IOException | RuntimeException e) {
            problem = "port " + config.port + " can't be used (" + e.getMessage() + ")";
            ShoppingList.LOGGER.warn("Browser view can't start: {}", problem);
        }
    }

    private static synchronized void stop() {
        if (server == null) return;
        Server.stop(server);
        server = null;
        problem = "";
    }

    private static boolean serverAvailable() {
        try {
            Class.forName("com.sun.net.httpserver.HttpServer", false, WebView.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    /** The /ssl web command: status and address, or turn the view on or off. */
    private static LiteralArgumentBuilder<FabricClientCommandSource> command() {
        return literal("ssl").then(literal("web")
            .executes(context -> {
                context.getSource().sendFeedback(status());
                return 1;
            })
            .then(literal("on").executes(context -> {
                setEnabled(true);
                context.getSource().sendFeedback(status());
                return 1;
            }))
            .then(literal("off").executes(context -> {
                setEnabled(false);
                context.getSource().sendFeedback(status());
                return 1;
            })));
    }

    private static Component status() {
        if (!isEnabled()) {
            return Component.translatable("skyblock-shopping-list.web.off").withStyle(ChatFormatting.YELLOW);
        }
        if (!isRunning()) {
            return Component.translatable("skyblock-shopping-list.web.problem", problem()).withStyle(ChatFormatting.RED);
        }
        return Component.translatable("skyblock-shopping-list.web.on", address()).withStyle(ChatFormatting.GREEN);
    }

    /** Everything that names the JDK HTTP server lives here, so the mod loads even when that module is missing. */
    private static final class Server {
        static Object start(int port) throws IOException {
            HttpServer http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 8);
            ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, ShoppingList.MOD_ID + "-web-view");
                t.setDaemon(true);
                return t;
            });
            http.setExecutor(executor);
            http.createContext("/", exchange -> handle(exchange, port));
            http.start();
            return new Running(http, executor);
        }

        static void stop(Object running) {
            Running r = (Running) running;
            r.http.stop(0);
            r.executor.shutdownNow();
        }

        private record Running(HttpServer http, ExecutorService executor) {}

        private static void handle(HttpExchange exchange, int port) throws IOException {
            try {
                String method = exchange.getRequestMethod();
                boolean head = "HEAD".equals(method);
                if (!WebViewData.hostAllowed(exchange.getRequestHeaders().getFirst("Host"), port)) {
                    send(exchange, 403, "text/plain", "Forbidden".getBytes(StandardCharsets.UTF_8), head, null);
                    return;
                }
                String path = exchange.getRequestURI().getPath();
                if ("/add".equals(path)) {
                    add(exchange, method, port);
                    return;
                }
                if ("/remove".equals(path) || "/clear".equals(path) || "/save".equals(path)
                    || "/load-saved".equals(path) || "/delete-saved".equals(path)) {
                    change(exchange, method, port, path);
                    return;
                }
                if (!head && !"GET".equals(method)) {
                    exchange.getResponseHeaders().set("Allow", "GET, HEAD");
                    send(exchange, 405, "text/plain", "Method not allowed".getBytes(StandardCharsets.UTF_8), head, null);
                    return;
                }
                if ("/".equals(path) || "/index.html".equals(path)) {
                    byte[] page = page();
                    if (page == null) {
                        send(exchange, 500, "text/plain", "Page missing".getBytes(StandardCharsets.UTF_8), head, null);
                    } else {
                        send(exchange, 200, "text/html; charset=utf-8", page, head, null);
                    }
                } else if ("/recipes.json".equals(path)) {
                    byte[] body = WebViewData.recipesJson(RecipeManager.getInstance().getRecipeNames())
                        .getBytes(StandardCharsets.UTF_8);
                    send(exchange, 200, "application/json", body, head, null);
                } else if ("/data.json".equals(path)) {
                    byte[] body = data().getBytes(StandardCharsets.UTF_8);
                    String etag = "\"" + Integer.toHexString(java.util.Arrays.hashCode(body)) + "\"";
                    if (etag.equals(exchange.getRequestHeaders().getFirst("If-None-Match"))) {
                        exchange.getResponseHeaders().set("ETag", etag);
                        headers(exchange, "application/json");
                        exchange.sendResponseHeaders(304, -1);
                        return;
                    }
                    send(exchange, 200, "application/json", body, head, etag);
                } else {
                    send(exchange, 404, "text/plain", "Not found".getBytes(StandardCharsets.UTF_8), head, null);
                }
            } catch (RuntimeException e) {
                ShoppingList.LOGGER.warn("Browser view request failed", e);
            } finally {
                exchange.close();
            }
        }

        private static String data() {
            SandboxWidget widget = SandboxWidget.getInstance();
            List<String> craftable = widget.getCraftableTexts();
            return WebViewData.toJson(widget.getDisplayRoot(), craftable, events(), SavedLists.names(),
                widget.getCurrentSavedList(), SkyblockDetector.isOnSkyblock(), System.currentTimeMillis());
        }

        /** The page, with this launch's code filled in. */
        private static byte[] page() throws IOException {
            try (InputStream in = WebView.class.getResourceAsStream(PAGE)) {
                if (in == null) return null;
                String html = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                return html.replace(TOKEN_MARK, TOKEN).getBytes(StandardCharsets.UTF_8);
            }
        }

        /**
         * POST /add {"recipe": ..., "amount": ...}: adds through {@link SandboxWidget#addToList}, on the game's
         * thread, like a click in the menu's picker. Needs this launch's code in X-SSL-Token (a custom header, so a
         * page on another site can't even send it without a preflight, which is refused), a loopback Origin and a
         * JSON body. Answers what happened: ADDED, INCREASED, FULL or WAITING (profile not known yet).
         */
        private static void add(HttpExchange exchange, String method, int port) throws IOException {
            String bodyText = changeBody(exchange, method, port);
            if (bodyText == null) return;
            WebViewData.AddRequest request = WebViewData.parseAdd(bodyText,
                RecipeManager.getInstance().getRecipeNames());
            if (request == null) {
                send(exchange, 400, "text/plain", "Unknown recipe or amount".getBytes(StandardCharsets.UTF_8), false,
                    null);
                return;
            }
            SandboxWidget widget = SandboxWidget.getInstance();
            String result = onGameThread(() -> widget.addToList(request.recipe(), request.amount()), "add");
            byte[] body = WebViewData.addResultJson(result, widget.getShoppingList().size(), widget.getMaxRecipes())
                .getBytes(StandardCharsets.UTF_8);
            send(exchange, 200, "application/json", body, false, null);
        }

        /**
         * The checks every change goes through: POST, a loopback Origin, this launch's code in X-SSL-Token and a JSON
         * body of at most 2 KB. Returns the body, or null after answering the refusal.
         */
        private static String changeBody(HttpExchange exchange, String method, int port) throws IOException {
            if (!"POST".equals(method)) {
                exchange.getResponseHeaders().set("Allow", "POST");
                send(exchange, 405, "text/plain", "Method not allowed".getBytes(StandardCharsets.UTF_8), false, null);
                return null;
            }
            var headers = exchange.getRequestHeaders();
            String type = headers.getFirst("Content-Type");
            if (!WebViewData.originAllowed(headers.getFirst("Origin"), port)
                || !WebViewData.tokenMatches(headers.getFirst("X-SSL-Token"), TOKEN)
                || type == null || !type.toLowerCase(java.util.Locale.ROOT).startsWith("application/json")) {
                send(exchange, 403, "text/plain", "Forbidden".getBytes(StandardCharsets.UTF_8), false, null);
                return null;
            }
            byte[] raw;
            try (InputStream in = exchange.getRequestBody()) {
                raw = in.readNBytes(MAX_BODY + 1);
            }
            if (raw.length > MAX_BODY) {
                send(exchange, 400, "text/plain", "Too large".getBytes(StandardCharsets.UTF_8), false, null);
                return null;
            }
            return new String(raw, StandardCharsets.UTF_8);
        }

        /**
         * POST /remove {"recipe": ...} takes one entry off the list (the List tab's ×), POST /clear {} empties it (its
         * Clear button), POST /save {"name": ...} saves the list under a name, replacing a saved list of that name
         * (Saved lists' name box and Save), POST /load-saved {"name": ...} swaps in a saved list (a click on its name in Saved lists)
         * and POST /delete-saved {"name": ...} deletes a saved list (its ×). Each runs the menu's own code on the
         * game's thread; the page asks the player to confirm Clear, loading and deleting. Answers DONE, UNCHANGED
         * (nothing by that name any more, or the list was already empty) or WAITING; a load also says how many
         * recipes were left off (over the limit, or already done).
         */
        private static void change(HttpExchange exchange, String method, int port, String path) throws IOException {
            String bodyText = changeBody(exchange, method, port);
            if (bodyText == null) return;
            SandboxWidget widget = SandboxWidget.getInstance();
            java.util.function.Supplier<SandboxWidget.EditResult> action;
            java.util.concurrent.atomic.AtomicReference<SandboxWidget.LoadResult> loaded =
                new java.util.concurrent.atomic.AtomicReference<>();
            if ("/remove".equals(path)) {
                List<String> onList = widget.getShoppingList().stream().map(e -> e.recipe).toList();
                String recipe = WebViewData.parseName(bodyText, "recipe", onList);
                action = recipe == null ? null : () -> widget.removeFromList(recipe);
            } else if ("/clear".equals(path)) {
                action = widget::clearList;
            } else if ("/save".equals(path)) {
                String name = WebViewData.parseNewName(bodyText, SavedLists.NAME_LIMIT);
                action = name == null ? null : () -> {
                    // As the List tab's Save: nothing to save from an empty list.
                    List<ShoppingListEntry> current = widget.getShoppingList();
                    if (current.isEmpty()) return SandboxWidget.EditResult.UNCHANGED;
                    SavedLists.save(name, current);
                    widget.setCurrentSavedList(name);
                    return SandboxWidget.EditResult.DONE;
                };
            } else if ("/load-saved".equals(path)) {
                String name = WebViewData.parseName(bodyText, "name", SavedLists.names());
                action = name == null ? null : () -> {
                    // As the List tab's loadSaved: replace the list, then mark this saved list as the current one.
                    List<ShoppingListEntry> entries = SavedLists.get(name);
                    if (entries == null) return SandboxWidget.EditResult.UNCHANGED;
                    SandboxWidget.LoadResult result = widget.replaceList(entries);
                    if (result == null) return SandboxWidget.EditResult.WAITING;
                    widget.setCurrentSavedList(name);
                    loaded.set(result);
                    return SandboxWidget.EditResult.DONE;
                };
            } else {
                String name = WebViewData.parseName(bodyText, "name", SavedLists.names());
                action = name == null ? null : () -> {
                    if (!SavedLists.delete(name)) return SandboxWidget.EditResult.UNCHANGED;
                    if (name.equals(widget.getCurrentSavedList())) widget.setCurrentSavedList("");
                    return SandboxWidget.EditResult.DONE;
                };
            }
            if (action == null) {
                byte[] body = WebViewData.addResultJson("UNCHANGED", widget.getShoppingList().size(),
                    widget.getMaxRecipes()).getBytes(StandardCharsets.UTF_8);
                send(exchange, 200, "application/json", body, false, null);
                return;
            }
            String result = onGameThread(action::get, "change");
            SandboxWidget.LoadResult load = loaded.get();
            byte[] body = WebViewData.changeResultJson(result, widget.getShoppingList().size(), widget.getMaxRecipes(),
                load == null ? 0 : load.dropped(), load == null ? 0 : load.skipped()).getBytes(StandardCharsets.UTF_8);
            send(exchange, 200, "application/json", body, false, null);
        }

        /** Runs {@code action} on the game's thread, like a click in the menu; BUSY if it takes over 5 seconds. */
        private static String onGameThread(java.util.function.Supplier<? extends Enum<?>> action, String what) {
            java.util.concurrent.CompletableFuture<Enum<?>> done = new java.util.concurrent.CompletableFuture<>();
            net.minecraft.client.Minecraft.getInstance().execute(() -> {
                try {
                    done.complete(action.get());
                } catch (RuntimeException e) {
                    done.completeExceptionally(e);
                }
            });
            try {
                return done.get(5, java.util.concurrent.TimeUnit.SECONDS).name();
            } catch (java.util.concurrent.TimeoutException e) {
                return "BUSY";
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return "BUSY";
            } catch (java.util.concurrent.ExecutionException e) {
                ShoppingList.LOGGER.warn("Browser view " + what + " failed", e.getCause());
                return "ERROR";
            }
        }

        private static void headers(HttpExchange exchange, String type) {
            var h = exchange.getResponseHeaders();
            h.set("Content-Type", type);
            h.set("Cache-Control", "no-store");
            h.set("X-Content-Type-Options", "nosniff");
            h.set("Referrer-Policy", "no-referrer");
            h.set("Content-Security-Policy",
                "default-src 'none'; script-src 'self' 'unsafe-inline'; style-src 'unsafe-inline'; "
                    + "connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'");
        }

        private static void send(HttpExchange exchange, int status, String type, byte[] body, boolean head,
                                 String etag) throws IOException {
            headers(exchange, type);
            if (etag != null) exchange.getResponseHeaders().set("ETag", etag);
            exchange.sendResponseHeaders(status, head ? -1 : body.length);
            if (!head) {
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            }
        }
    }
}
