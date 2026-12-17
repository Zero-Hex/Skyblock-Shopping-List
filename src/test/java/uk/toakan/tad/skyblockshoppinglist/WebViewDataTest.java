package uk.toakan.tad.skyblockshoppinglist;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WebViewDataTest {
    @Test
    void splitsTotalFromListAndCountsCraftable() {
        RecipeManager.RecipeNode total = new RecipeManager.RecipeNode("Total", 64, 64, new ArrayList<>(List.of(
            new RecipeManager.RecipeNode("Rough Topaz Gemstone", 64, 64, null))));
        RecipeManager.RecipeNode fine = new RecipeManager.RecipeNode("Fine Topaz Gemstone", 34, 80, new ArrayList<>(List.of(
            new RecipeManager.RecipeNode("Flawed Topaz Gemstone", 0, 800, null))));
        fine.toCraft = 10;
        fine.progress = 0.5f;
        RecipeManager.RecipeNode root = new RecipeManager.RecipeNode("Shopping list", 0, 0,
            new ArrayList<>(List.of(total, fine)));

        JsonObject json = JsonParser.parseString(
            WebViewData.toJson(root, List.of("10× Fine Topaz Gemstone"), true, 0)).getAsJsonObject();

        assertTrue(json.get("onSkyblock").getAsBoolean());
        assertEquals("Rough Topaz Gemstone",
            json.getAsJsonObject("total").getAsJsonArray("children").get(0).getAsJsonObject().get("name").getAsString());
        assertEquals(1, json.getAsJsonArray("list").size());
        JsonObject row = json.getAsJsonArray("list").get(0).getAsJsonObject();
        assertEquals("Fine Topaz Gemstone", row.get("name").getAsString());
        assertEquals(44, row.get("left").getAsInt());
        assertEquals(10, row.get("toCraft").getAsInt());
        assertEquals(1, row.getAsJsonArray("children").size());
        assertEquals("10× Fine Topaz Gemstone", json.getAsJsonArray("craftable").get(0).getAsString());
    }

    @Test
    void emptyListGivesEmptyArrays() {
        JsonObject json = JsonParser.parseString(WebViewData.toJson(null, List.of(), false, 0)).getAsJsonObject();
        assertEquals(0, json.getAsJsonArray("list").size());
        assertEquals(0, json.getAsJsonArray("craftable").size());
        assertFalse(json.has("total"));
    }

    @Test
    void eventsAreListedInOrder() {
        JsonObject json = JsonParser.parseString(WebViewData.toJson(null, List.of(), List.of(
            new WebViewData.Event(1, "READY", "Ready to craft", "1× Fine Topaz Gemstone"),
            new WebViewData.Event(2, "ACHIEVED", "Achieved", "1× Fine Topaz Gemstone")), true, 0)).getAsJsonObject();
        assertEquals(2, json.getAsJsonArray("events").size());
        JsonObject second = json.getAsJsonArray("events").get(1).getAsJsonObject();
        assertEquals(2, second.get("id").getAsLong());
        assertEquals("ACHIEVED", second.get("kind").getAsString());
        assertEquals("1× Fine Topaz Gemstone", second.get("message").getAsString());
    }

    @Test
    void onlyLoopbackHostsOnThePort() {
        assertTrue(WebViewData.hostAllowed("127.0.0.1:8765", 8765));
        assertTrue(WebViewData.hostAllowed("LOCALHOST:8765", 8765));
        assertTrue(WebViewData.hostAllowed("[::1]:8765", 8765));
        assertFalse(WebViewData.hostAllowed("evil.example:8765", 8765));
        assertFalse(WebViewData.hostAllowed("127.0.0.1:8766", 8765));
        assertFalse(WebViewData.hostAllowed("127.0.0.1", 8765));
        assertFalse(WebViewData.hostAllowed(null, 8765));
    }
}
