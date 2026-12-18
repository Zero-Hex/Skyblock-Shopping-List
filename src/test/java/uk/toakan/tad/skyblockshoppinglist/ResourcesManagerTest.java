package uk.toakan.tad.skyblockshoppinglist;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResourcesManagerTest {
    private static final Map<String, Map<String, Integer>> RECIPES = Map.of(
        "Top", Map.of("Mid", 1, "Raw", 2),
        "Mid", Map.of("Low", 1),
        "Low", Map.of("Raw", 1));

    @Test
    void socketedGemsCountOnlyWhenTheSettingIsOn() {
        // 47 loose Fine Topaz and 4 socketed in gear, with a Have total goal of 80: 33 to get, not 29.
        assertEquals(47, ResourcesManager.held(47, 4, false));
        assertEquals(33, 80 - ResourcesManager.held(47, 4, false));
        assertEquals(51, ResourcesManager.held(47, 4, true));
        assertEquals(Integer.MAX_VALUE, ResourcesManager.held(Integer.MAX_VALUE, 4, true));
    }

    @Test
    void heightCountsCraftingStepsUnderAnItem() {
        Map<String, Integer> memo = new HashMap<>();
        assertEquals(3, ResourcesManager.height("Top", RECIPES, memo, 0));
        assertEquals(2, ResourcesManager.height("Mid", RECIPES, memo, 0));
        assertEquals(0, ResourcesManager.height("Raw", RECIPES, memo, 0));
    }

    @Test
    void heightStopsOnACycle() {
        Map<String, Map<String, Integer>> cyclic = Map.of("A", Map.of("B", 1), "B", Map.of("A", 1));
        assertTrue(ResourcesManager.height("A", cyclic, new HashMap<>(), 0) >= 1);
    }

    @Test
    void stockOrderPutsDeepestFirstAndKeepsTiesInOrder() {
        List<String> names = List.of("Raw", "Low", "Mid", "Other");
        assertEquals(List.of(0, 1, 2, 3), ResourcesManager.stockOrder(names, RECIPES, null));
        assertEquals(List.of(2, 1, 0, 3), ResourcesManager.stockOrder(names, RECIPES, new HashMap<>()));
    }

    @Test
    void levelTotalSumsRowsAcrossTrees() {
        List<RecipeManager.RecipeNode> trees = List.of(tree(), tree());
        RecipeManager.RecipeNode total = ResourcesManager.levelTotalOf(trees, Map.of(), 1);
        assertEquals(4, total.amount);
        assertEquals(16, total.required);
        // Rows still missing come first.
        assertEquals("X", total.ingredients.get(0).name);
        assertEquals(4, total.ingredients.get(0).amount);
        assertEquals(10, total.ingredients.get(0).required);
        assertEquals("Y", total.ingredients.get(1).name);
        assertEquals(6, total.ingredients.get(1).required);
    }

    @Test
    void levelTotalCountsStockHeldDeeper() {
        // X at level 1 is all missing; the held 3 went to the X deeper down, which level 1 doesn't reach.
        RecipeManager.RecipeNode root = new RecipeManager.RecipeNode("R", 1, 1, List.of(
            new RecipeManager.RecipeNode("X", 5, 5, List.of()),
            new RecipeManager.RecipeNode("M", 1, 1, List.of(new RecipeManager.RecipeNode("X", 0, 3, List.of())))));
        RecipeManager.RecipeNode total = ResourcesManager.levelTotalOf(List.of(root), Map.of("X", 3), 1);
        RecipeManager.RecipeNode x = total.ingredients.stream().filter(n -> n.name.equals("X")).findFirst().orElseThrow();
        assertEquals(2, x.amount);
        assertEquals(5, x.required);
    }

    @Test
    void levelTotalCapsHeldStockAtRequired() {
        RecipeManager.RecipeNode total = ResourcesManager.levelTotalOf(List.of(tree()), Map.of("X", 100), 1);
        RecipeManager.RecipeNode x = total.ingredients.stream().filter(n -> n.name.equals("X")).findFirst().orElseThrow();
        assertEquals(0, x.amount);
        assertEquals(5, x.required);
        assertEquals(0, x.toCraft);
    }

    /** 160 Diamond make 1 Enchanted Diamond, 160 of those 1 Enchanted Diamond Block. */
    private static final Map<String, Map<String, Integer>> DIAMONDS = Map.of(
        "Enchanted Diamond Block", Map.of("Enchanted Diamond", 160),
        "Enchanted Diamond", Map.of("Diamond", 160));

    /** Have total 30 Enchanted Diamond Blocks with 25 held: 5 left, all their Diamonds missing. */
    private static RecipeManager.RecipeNode fiveBlocksLeft() {
        RecipeManager.RecipeNode diamond = new RecipeManager.RecipeNode("Diamond", 128_000, 128_000, List.of());
        RecipeManager.RecipeNode enchanted = new RecipeManager.RecipeNode("Enchanted Diamond", 800, 800, List.of(diamond));
        return new RecipeManager.RecipeNode("Enchanted Diamond Block", 5, 30, List.of(enchanted));
    }

    @Test
    void rawTotalCountsHeldHigherTiersAsDone() {
        RecipeManager.RecipeNode total = ResourcesManager.totalOf(List.of(fiveBlocksLeft()), DIAMONDS, Map.of());
        RecipeManager.RecipeNode diamond = total.ingredients.get(0);
        assertEquals("Diamond", diamond.name);
        // Still 128,000 Diamonds left, but out of all 30 blocks' worth: the 25 held are 640,000 done.
        assertEquals(128_000, diamond.amount);
        assertEquals(768_000, diamond.required);
        assertEquals(640_000f / 768_000f, ResourcesManager.totalProgress(total), 1e-6);
    }

    @Test
    void rawTotalCountsAPartMadeStepAsDone() {
        // One block to make, 100 of its 160 Enchanted Diamonds held: 60 still to make from 9,600 Diamonds.
        RecipeManager.RecipeNode diamond = new RecipeManager.RecipeNode("Diamond", 9_600, 9_600, List.of());
        RecipeManager.RecipeNode enchanted = new RecipeManager.RecipeNode("Enchanted Diamond", 60, 160, List.of(diamond));
        RecipeManager.RecipeNode block = new RecipeManager.RecipeNode("Enchanted Diamond Block", 1, 1, List.of(enchanted));
        RecipeManager.RecipeNode row = ResourcesManager.totalOf(List.of(block), DIAMONDS, Map.of()).ingredients.get(0);
        assertEquals(9_600, row.amount);
        assertEquals(25_600, row.required);
    }

    @Test
    void rawTotalCountsAHeldIntermediateLeafAsDone() {
        // A Gear takes 2 Enchanted Diamonds and 1 Iron; both Enchanted Diamonds are held, so they aren't broken down.
        Map<String, Map<String, Integer>> recipes = Map.of(
            "Gear", Map.of("Enchanted Diamond", 2, "Iron", 1),
            "Enchanted Diamond", Map.of("Diamond", 160),
            "Iron Gear", Map.of("Gear", 1, "Diamond", 10));
        RecipeManager.RecipeNode heldEnchanted = new RecipeManager.RecipeNode("Enchanted Diamond", 0, 2, List.of());
        RecipeManager.RecipeNode iron = new RecipeManager.RecipeNode("Iron", 1, 1, List.of());
        RecipeManager.RecipeNode gear = new RecipeManager.RecipeNode("Gear", 1, 1, List.of(heldEnchanted, iron));
        RecipeManager.RecipeNode diamond = new RecipeManager.RecipeNode("Diamond", 10, 10, List.of());
        RecipeManager.RecipeNode root = new RecipeManager.RecipeNode("Iron Gear", 1, 1, List.of(gear, diamond));
        RecipeManager.RecipeNode total = ResourcesManager.totalOf(List.of(root), recipes, Map.of());
        RecipeManager.RecipeNode row = total.ingredients.stream().filter(n -> n.name.equals("Diamond")).findFirst().orElseThrow();
        assertEquals(10, row.amount);
        assertEquals(330, row.required);
        // The held Enchanted Diamonds aren't listed themselves: the Total only lists raw materials.
        assertTrue(total.ingredients.stream().noneMatch(n -> n.name.equals("Enchanted Diamond")));
    }

    @Test
    void rawTotalAddsNoRowsForFinishedEntries() {
        RecipeManager.RecipeNode done = new RecipeManager.RecipeNode("Enchanted Diamond Block", 0, 3,
            List.of(new RecipeManager.RecipeNode("Enchanted Diamond", 0, 0, List.of(
                new RecipeManager.RecipeNode("Diamond", 0, 0, List.of())))));
        RecipeManager.RecipeNode total = ResourcesManager.totalOf(List.of(done), DIAMONDS, Map.of());
        assertTrue(total.ingredients.isEmpty());
    }

    @Test
    void levelTotalCountsHeldEntriesAtItsLevel() {
        RecipeManager.RecipeNode total = ResourcesManager.levelTotalOf(List.of(fiveBlocksLeft()), Map.of(), 1,
            DIAMONDS, Map.of());
        RecipeManager.RecipeNode enchanted = total.ingredients.get(0);
        assertEquals("Enchanted Diamond", enchanted.name);
        assertEquals(800, enchanted.amount);
        // 25 held blocks are 4,000 Enchanted Diamonds done.
        assertEquals(4_800, enchanted.required);
    }

    @Test
    void breakdownCountsYieldsAsAShare() {
        Map<String, Double> out = new HashMap<>();
        ResourcesManager.addBreakdown("Pack", 1, Integer.MAX_VALUE, Map.of("Pack", Map.of("Raw", 8)), Map.of("Pack", 4),
            out, 0);
        assertEquals(2.0, out.get("Raw"), 1e-9);
    }

    @Test
    void totalProgressIsHaveOverNeedOfItsRows() {
        RecipeManager.RecipeNode a = new RecipeManager.RecipeNode("A", 10, 100, List.of());
        RecipeManager.RecipeNode b = new RecipeManager.RecipeNode("B", 0, 100, List.of());
        RecipeManager.RecipeNode total = new RecipeManager.RecipeNode("Total", 10, 200, List.of(a, b));
        assertEquals(0.95f, ResourcesManager.totalProgress(total), 1e-6);
    }

    private static RecipeManager.RecipeNode tree() {
        return new RecipeManager.RecipeNode("R", 1, 1, List.of(
            new RecipeManager.RecipeNode("Y", 0, 3, List.of()),
            new RecipeManager.RecipeNode("X", 2, 5, List.of())));
    }
}
