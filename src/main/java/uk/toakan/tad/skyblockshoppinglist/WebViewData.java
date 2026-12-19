package uk.toakan.tad.skyblockshoppinglist;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * Browser view only: the JSON the page at {@code /data.json} shows. Built from the same tree and Craftable lines the
 * HUD draws, so the page never works anything out on its own. Holds no profile id, file path or player name.
 */
final class WebViewData {
    private static final Gson GSON = new Gson();

    private WebViewData() {}

    /**
     * {@code root} is the HUD's synthetic root (children: Total when shown, then one tree per list entry), or null
     * when the list is empty. {@code craftable} is the Craftable lines, most first.
     */
    /** A done or ready notice the mod sent, numbered so the page shows each once. */
    record Event(long id, String kind, String title, String message) {}

    static String toJson(RecipeManager.RecipeNode root, List<String> craftable, boolean onSkyblock, long now) {
        return toJson(root, craftable, List.of(), onSkyblock, now);
    }

    static String toJson(RecipeManager.RecipeNode root, List<String> craftable, List<Event> events, boolean onSkyblock,
                         long now) {
        return toJson(root, craftable, events, List.of(), "", onSkyblock, now);
    }

    /** As above, plus the names of the saved lists (List tab > Saved lists) and the one last loaded or saved. */
    static String toJson(RecipeManager.RecipeNode root, List<String> craftable, List<Event> events, List<String> saved,
                         String currentSaved, boolean onSkyblock, long now) {
        JsonObject out = new JsonObject();
        out.addProperty("onSkyblock", onSkyblock);
        JsonArray list = new JsonArray();
        JsonObject total = null;
        if (root != null && root.ingredients != null) {
            for (RecipeManager.RecipeNode top : root.ingredients) {
                if (top == null) continue;
                // The Total is the only top-level row named so; recipes are list entries.
                if (total == null && "Total".equals(top.name) && list.isEmpty()) {
                    total = node(top, now, 0);
                } else {
                    list.add(node(top, now, 0));
                }
            }
        }
        out.add("list", list);
        if (total != null) out.add("total", total);
        JsonArray lines = new JsonArray();
        if (craftable != null) for (String line : craftable) lines.add(line);
        out.add("craftable", lines);
        JsonArray notices = new JsonArray();
        if (events != null) {
            for (Event e : events) {
                JsonObject o = new JsonObject();
                o.addProperty("id", e.id());
                o.addProperty("kind", e.kind());
                o.addProperty("title", e.title());
                o.addProperty("message", e.message());
                notices.add(o);
            }
        }
        out.add("events", notices);
        JsonArray savedNames = new JsonArray();
        if (saved != null) for (String name : saved) savedNames.add(name);
        out.add("saved", savedNames);
        out.addProperty("currentSaved", currentSaved == null ? "" : currentSaved);
        return GSON.toJson(out);
    }

    private static JsonObject node(RecipeManager.RecipeNode node, long now, int depth) {
        JsonObject o = new JsonObject();
        o.addProperty("name", node.name);
        o.addProperty("required", node.required);
        // Still to get, the missing part plus what can be crafted from held stock (as the HUD's Remaining).
        o.addProperty("left", Math.max(0L, node.left(false)));
        o.addProperty("missing", Math.max(0, node.amount));
        o.addProperty("toCraft", Math.max(0, node.toCraft));
        o.addProperty("progress", Math.max(0f, Math.min(1f, node.progress)));
        if (node.uncertain) o.addProperty("uncertain", true);
        if (node.cooking) o.addProperty("cooking", true);
        long forge = node.forgeLeft(now);
        if (forge > 0) o.addProperty("forgeLeftMs", forge);
        if (node.ownLock != null && !node.ownLock.isEmpty()) o.addProperty("lock", node.ownLock);
        if (node.ingredients != null && !node.ingredients.isEmpty() && depth < RecipeManager.MAX_DEPTH) {
            JsonArray children = new JsonArray();
            for (RecipeManager.RecipeNode child : node.ingredients) {
                if (child != null) children.add(node(child, now, depth + 1));
            }
            o.add("children", children);
        }
        return o;
    }

    /**
     * True when the Host header names this machine's loopback on our port. Turns away pages on other sites that
     * point their own host name at 127.0.0.1 (DNS rebinding) to read the list.
     */
    static boolean hostAllowed(String host, int port) {
        if (host == null) return false;
        String h = host.trim().toLowerCase(Locale.ROOT);
        String p = ":" + port;
        return h.equals("127.0.0.1" + p) || h.equals("localhost" + p) || h.equals("[::1]" + p);
    }

    /** Most the page may add in one go, as in the in-game amount field. */
    static final int MAX_ADD = 1_000_000;

    /** What the page asks to add: a recipe the mod knows and an amount. */
    record AddRequest(String recipe, int amount) {}

    /**
     * Reads the page's {"recipe": ..., "amount": ...}. Null when it isn't that, the recipe isn't one the mod knows
     * (exact name, as the in-game picker lists it) or the amount is outside 1 to {@link #MAX_ADD}.
     */
    static AddRequest parseAdd(String body, Collection<String> knownRecipes) {
        if (body == null || knownRecipes == null) return null;
        try {
            JsonElement parsed = JsonParser.parseString(body);
            if (!parsed.isJsonObject()) return null;
            JsonObject o = parsed.getAsJsonObject();
            JsonElement r = o.get("recipe"), a = o.get("amount");
            if (r == null || a == null || !r.isJsonPrimitive() || !a.isJsonPrimitive()) return null;
            if (!r.getAsJsonPrimitive().isString() || !a.getAsJsonPrimitive().isNumber()) return null;
            String recipe = r.getAsString();
            double amount = a.getAsDouble();
            if (amount != Math.floor(amount) || amount < 1 || amount > MAX_ADD) return null;
            if (!knownRecipes.contains(recipe)) return null;
            return new AddRequest(recipe, (int) amount);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Reads {"<field>": "<name>"} from the page (a recipe to take off the list, a saved list to delete). Null when it
     * isn't that, or the name isn't one of {@code allowed} (exact match), so only something that exists is touched.
     */
    static String parseName(String body, String field, Collection<String> allowed) {
        if (body == null || field == null || allowed == null) return null;
        try {
            JsonElement parsed = JsonParser.parseString(body);
            if (!parsed.isJsonObject()) return null;
            JsonElement n = parsed.getAsJsonObject().get(field);
            if (n == null || !n.isJsonPrimitive() || !n.getAsJsonPrimitive().isString()) return null;
            String name = n.getAsString();
            return allowed.contains(name) ? name : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Reads {"name": ...} for a new saved list: the name trimmed, with control characters taken out, as the List
     * tab's name box allows. Null when it isn't that, is empty, or is longer than {@code limit}.
     */
    static String parseNewName(String body, int limit) {
        if (body == null) return null;
        try {
            JsonElement parsed = JsonParser.parseString(body);
            if (!parsed.isJsonObject()) return null;
            JsonElement n = parsed.getAsJsonObject().get("name");
            if (n == null || !n.isJsonPrimitive() || !n.getAsJsonPrimitive().isString()) return null;
            String name = n.getAsString().replaceAll("\\p{Cntrl}", "").trim();
            return name.isEmpty() || name.length() > limit ? null : name;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The page's copy of this launch's code matches, compared in constant time. */
    static boolean tokenMatches(String given, String expected) {
        if (given == null || expected == null || expected.isEmpty()) return false;
        return MessageDigest.isEqual(given.getBytes(StandardCharsets.UTF_8), expected.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * For a change request: no Origin (some browsers leave it off same-origin requests), or one of this machine's
     * loopback addresses on our port. Any other site's page is turned away.
     */
    static boolean originAllowed(String origin, int port) {
        if (origin == null) return true;
        String o = origin.trim().toLowerCase(Locale.ROOT);
        String p = ":" + port;
        return o.equals("http://127.0.0.1" + p) || o.equals("http://localhost" + p) || o.equals("http://[::1]" + p);
    }

    /** The recipe names for the page's search, as a JSON array. */
    static String recipesJson(List<String> names) {
        JsonArray out = new JsonArray();
        if (names != null) for (String n : names) out.add(n);
        return GSON.toJson(out);
    }

    /** The answer to an add: what happened, and how full the list is. */
    static String addResultJson(String result, int size, int max) {
        JsonObject o = new JsonObject();
        o.addProperty("result", result);
        o.addProperty("size", size);
        o.addProperty("max", max);
        return GSON.toJson(o);
    }

    /**
     * The answer to a remove, clear, load or delete: as {@link #addResultJson}, plus, for a load, the recipes left off
     * because the list was full ({@code dropped}) or because they were already done ({@code skipped}).
     */
    static String changeResultJson(String result, int size, int max, int dropped, int skipped) {
        JsonObject o = JsonParser.parseString(addResultJson(result, size, max)).getAsJsonObject();
        o.addProperty("dropped", dropped);
        o.addProperty("skipped", skipped);
        return GSON.toJson(o);
    }
}
