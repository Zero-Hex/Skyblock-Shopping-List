package uk.toakan.tad.skyblockshoppinglist;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ItemNamesTest {
    @Test
    void cleanDropsFormattingGlyphsAndExtraSpaces() {
        assertEquals("☘ Fine Jade Gemstone", ItemNames.clean("§a☘ Fine  Jade Gemstone✪✪"));
        assertEquals("Perfect Sapphire Gemstone", ItemNames.clean(" Perfect Sapphire Gemstone"));
        assertEquals("", ItemNames.clean(null));
    }

    @Test
    void normalizeMatchesEverySpelling() {
        assertEquals("fine jade gemstone", ItemNames.normalize("☘ Fine Jade Gemstone"));
        assertEquals("fine jade gemstone", ItemNames.normalize("Fine Jade Gemstone"));
        assertEquals("cobblestone", ItemNames.normalize("§fCobblestone"));
    }

    @Test
    void socketedGemsAreTrackedApartFromLooseOnes() {
        String socketed = ItemNames.socketed("Fine Topaz Gemstone");
        assertEquals("Fine Topaz Gemstone (Socketed)", socketed);
        // A different lookup key from every spelling of the loose gem, so the two counts never merge.
        assertFalse(ItemNames.normalize(socketed).equals(ItemNames.normalize("✧ Fine Topaz Gemstone")));
        assertEquals(ItemNames.normalize(socketed), ItemNames.normalize(ItemNames.socketed("✧ Fine Topaz Gemstone")));
        assertTrue(ItemNames.isSocketed(socketed));
        assertFalse(ItemNames.isSocketed("Fine Topaz Gemstone"));
    }

    @Test
    void junkIsDigitsOrBlank() {
        assertTrue(ItemNames.isJunk(null));
        assertTrue(ItemNames.isJunk("  "));
        assertTrue(ItemNames.isJunk("123"));
        assertFalse(ItemNames.isJunk("FTX 3070"));
    }
}
