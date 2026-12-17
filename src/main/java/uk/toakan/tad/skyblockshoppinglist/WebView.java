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
 * Browser view (this branch only): serves the shopping list, Craftable and Total on a page at
 * {@code http://127.0.0.1:<port>/}, for a second screen. Off by default. It only ever listens on the loopback
 * address, so no other computer can open it; it only answers GET for two paths and never changes anything in the
 * game. Uses the JDK's built-in HTTP server (module jdk.httpserver); when the Java runtime lacks it, the view
 * stays off and says so in the log.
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
                if (!head && !"GET".equals(method)) {
                    exchange.getResponseHeaders().set("Allow", "GET, HEAD");
                    send(exchange, 405, "text/plain", "Method not allowed".getBytes(StandardCharsets.UTF_8), head, null);
                    return;
                }
                String path = exchange.getRequestURI().getPath();
                if ("/".equals(path) || "/index.html".equals(path)) {
                    byte[] page = page();
                    if (page == null) {
                        send(exchange, 500, "text/plain", "Page missing".getBytes(StandardCharsets.UTF_8), head, null);
                    } else {
                        send(exchange, 200, "text/html; charset=utf-8", page, head, null);
                    }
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
            return WebViewData.toJson(widget.getDisplayRoot(), craftable, events(), SkyblockDetector.isOnSkyblock(),
                System.currentTimeMillis());
        }

        private static byte[] page() throws IOException {
            try (InputStream in = WebView.class.getResourceAsStream(PAGE)) {
                return in == null ? null : in.readAllBytes();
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
