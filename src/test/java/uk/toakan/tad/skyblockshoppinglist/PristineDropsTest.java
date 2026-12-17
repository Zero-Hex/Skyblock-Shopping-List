package uk.toakan.tad.skyblockshoppinglist;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PristineDropsTest {
    @Test
    void readsPristineMessages() {
        assertEquals(Map.entry("❈ Flawed Amethyst Gemstone", 2),
            PristineDrops.parse("PRISTINE! You found ❈ Flawed Amethyst Gemstone x2!"));
        assertEquals(Map.entry("Flawed Topaz Gemstone", 1),
            PristineDrops.parse("PRISTINE! You found Flawed Topaz Gemstone!"));
        assertEquals(Map.entry("✧ Flawed Topaz Gemstone", 1234),
            PristineDrops.parse("  PRISTINE! You found ✧ Flawed Topaz Gemstone x1,234!  "));
    }

    @Test
    void ignoresOtherChat() {
        assertNull(PristineDrops.parse("[MVP+] Someone: PRISTINE! You found ❈ Flawed Amethyst Gemstone x2!"));
        assertNull(PristineDrops.parse("PRISTINE! You found a Coal x2!"));
        assertNull(PristineDrops.parse("PRISTINE! You found ❈ Flawed Amethyst Gemstone x0!"));
    }

    @Test
    void sackSummaryDoesNotCountPristineGemsTwice() {
        PristineDrops drops = new PristineDrops();
        drops.counted("❈ Flawed Amethyst Gemstone", 2, 0);
        drops.counted("❈ Flawed Amethyst Gemstone", 1, 1_000);
        Map<String, Integer> summary = new LinkedHashMap<>();
        summary.put("Flawed Amethyst Gemstone", 4);
        summary.put("Rough Amethyst Gemstone", 300);
        assertEquals(Map.of("Flawed Amethyst Gemstone", 1, "Rough Amethyst Gemstone", 300),
            drops.discount(summary, 20_000));
        // All three were matched, so the next summary counts in full.
        assertEquals(Map.of("Flawed Amethyst Gemstone", 2),
            drops.discount(Map.of("Flawed Amethyst Gemstone", 2), 40_000));
    }

    @Test
    void summaryWithoutPristineGemsIsUnchanged() {
        PristineDrops drops = new PristineDrops();
        drops.counted("✧ Flawed Topaz Gemstone", 2, 0);
        Map<String, Integer> summary = Map.of("Rough Topaz Gemstone", 160, "Flawed Topaz Gemstone", -5);
        assertEquals(summary, drops.discount(summary, 30_000));
    }

    @Test
    void oldDropsStopMatching() {
        PristineDrops drops = new PristineDrops();
        drops.counted("✧ Flawed Topaz Gemstone", 2, 0);
        Map<String, Integer> summary = Map.of("Flawed Topaz Gemstone", 2);
        assertEquals(summary, drops.discount(summary, PristineDrops.MATCH_WINDOW_MS + 1));
    }
}
