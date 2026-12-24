package uk.toakan.tad.skyblockshoppinglist;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StorageReaderTest {
    @Test
    void onlySackItemsCountInSackMenus() {
        assertTrue(StorageReader.isTrackedContainer("Sack of Sacks"));
        assertTrue(StorageReader.isTrackedContainer("Agronomy Sack"));
        assertTrue(StorageReader.isSackName("Small Agronomy Sack"));
        assertTrue(StorageReader.isSackName("Large Enchanted Mining Sack"));
        assertFalse(StorageReader.isSackName("Enchanted Wheat"));
        assertFalse(StorageReader.isSackName("Sack of Sacks"));
        assertFalse(StorageReader.isSackName("Pocket Sack-in-a-Sack"));
    }
}
