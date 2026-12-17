package uk.toakan.tad.skyblockshoppinglist;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Settings > Rows > Folded rows count craftable: what a row counts as still to get. */
class FoldedRowsTest {
    /**
     * Goal 80 Fine Topaz with 36 Fine held, and Flawed plus Rough enough for 10 more Fine (80 to 1 each tier):
     * the planner says 34 missing and 10 to craft.
     */
    private static RecipeManager.RecipeNode fineTopaz() {
        RecipeManager.RecipeNode flawed = new RecipeManager.RecipeNode("✧ Flawed Topaz Gemstone", 2720, 3520,
            Collections.emptyList());
        RecipeManager.RecipeNode fine = new RecipeManager.RecipeNode("✧ Fine Topaz Gemstone", 34, 80, List.of(flawed));
        fine.toCraft = 10;
        return fine;
    }

    @Test
    void unfoldedRowCountsOnlyHeldItems() {
        RecipeManager.RecipeNode fine = fineTopaz();
        // 44× still to get, shown as 36/80 held.
        assertEquals(44, fine.left(false));
        assertEquals(36, fine.required - fine.left(false));
    }

    @Test
    void foldedRowCountsLowerTiersAsTheItemTheyMake() {
        RecipeManager.RecipeNode fine = fineTopaz();
        // 34× still to get, shown as 46/80: the 10 craftable Fine count as done.
        assertEquals(34, fine.left(true));
        assertEquals(46, fine.required - fine.left(true));
    }

    @Test
    void nothingCraftableChangesNothing() {
        RecipeManager.RecipeNode fine = fineTopaz();
        fine.toCraft = 0;
        fine.amount = 44;
        assertEquals(fine.left(false), fine.left(true));
    }

    @Test
    void everythingCraftableLeavesNothingToGet() {
        RecipeManager.RecipeNode fine = fineTopaz();
        fine.amount = 0;
        fine.toCraft = 44;
        assertEquals(0, fine.left(true));
        assertEquals(44, fine.left(false));
    }

    @Test
    void bigCountsDoNotOverflow() {
        RecipeManager.RecipeNode node = new RecipeManager.RecipeNode("Coins", Integer.MAX_VALUE, Integer.MAX_VALUE,
            Collections.emptyList());
        node.toCraft = Integer.MAX_VALUE;
        assertEquals(2L * Integer.MAX_VALUE, node.left(false));
        assertEquals(Integer.MAX_VALUE, node.left(true));
    }

    @Test
    void onlyRowsWithStepsCountAsFolded() {
        assertTrue(fineTopaz().hasSteps());
        assertFalse(new RecipeManager.RecipeNode("✧ Rough Topaz Gemstone", 5, 5, Collections.emptyList()).hasSteps());
        assertFalse(new RecipeManager.RecipeNode("✧ Rough Topaz Gemstone", 5, 5, null).hasSteps());
    }
}
