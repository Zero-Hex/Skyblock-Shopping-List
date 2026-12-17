package uk.toakan.tad.skyblockshoppinglist;

import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads Hypixel's periodic "[Sacks] +12 items, -3 items. (Last 30s.)" chat summary. Items that go
 * straight into sacks while mining only show up here. The per-item changes are in the hover text of the
 * "+N items" / "-N items" parts, one per line ("+64 Coal (Mining Sack)"). Also reads Pristine gem drops
 * ({@link PristineDrops}), which go straight into the Gemstones Sack. Observes messages only; never cancels or
 * edits them.
 */
public final class SackChatListener {
    /**
     * The whole message, "[Sacks] +12 items, -3 items. (Last 30s.)". Player chat always starts with the
     * sender's name or a channel prefix, so a player typing "[Sacks] ..." can't match.
     */
    private static final Pattern SACKS_MESSAGE = Pattern.compile("^\\[Sacks] [+-][\\d,]+ items?.*\\(Last \\d+s\\.\\)$");
    /** "+1,234 Enchanted Coal (Mining Sack)": optional sign, count, item name, optional sack name. */
    private static final Pattern ITEM_LINE = Pattern.compile("^\\s*([+-]?)([\\d,]+)\\s+(.+?)(?:\\s+\\([^()]*\\))?\\s*$");

    /** Pristine gems counted from their own message, so the "[Sacks]" summary doesn't count them again. */
    private static final PristineDrops PRISTINE = new PristineDrops();

    private SackChatListener() {}

    public static void register() {
        // Every message fires exactly one of these: hidden by another mod (e.g. a chat filter) or shown.
        ClientReceiveMessageEvents.GAME.register(SackChatListener::read);
        ClientReceiveMessageEvents.GAME_CANCELED.register(SackChatListener::read);
    }

    private static void read(Component message, boolean overlay) {
        if (overlay || !SkyblockDetector.isTracking()) return;
        try {
            onGameMessage(message);
        } catch (RuntimeException e) {
            ShoppingList.LOGGER.warn("Could not parse sack message: {}", message.getString(), e);
        }
    }

    private static void onGameMessage(Component message) {
        String text = message.getString().strip();
        if (readPristine(text)) return;
        if (!SACKS_MESSAGE.matcher(text).matches()) return;

        // A set of texts: several parts of the message can carry their own copy of the same hover list.
        Set<String> hoverTexts = new LinkedHashSet<>();
        collectHoverTexts(message, hoverTexts);

        Map<String, Integer> deltas = parseHoverTexts(hoverTexts);
        if (deltas.isEmpty()) {
            // Logged so a changed message format can be diagnosed from latest.log.
            ShoppingList.debug("Unrecognised [Sacks] message: {} | hover: {}", text, hoverTexts);
            return;
        }
        Map<String, Integer> fresh = PRISTINE.discount(deltas, System.currentTimeMillis());
        ShoppingList.debug("[Sacks] read: {} (new after Pristine drops: {})", deltas, fresh);
        SackReader.getInstance().applyChatDeltas(fresh);
    }

    /**
     * Counts the gems of a "PRISTINE! You found ❈ Flawed Amethyst Gemstone x2!" message, which go straight into
     * the Gemstones Sack. Only once that sack has been read: without one the gems land in the inventory, which is
     * counted from there. Returns whether {@code text} was such a message.
     */
    private static boolean readPristine(String text) {
        Map.Entry<String, Integer> drop = PristineDrops.parse(text);
        if (drop == null) return false;
        if (!SackReader.getInstance().isSackItemRead(drop.getKey())) {
            ShoppingList.debug("Pristine drop not counted, Gemstones Sack not read yet: {}", text);
            return true;
        }
        ShoppingList.debug("Pristine drop: {} x{}", drop.getKey(), drop.getValue());
        PRISTINE.counted(drop.getKey(), drop.getValue(), System.currentTimeMillis());
        SackReader.getInstance().applyChatDeltas(Map.of(drop.getKey(), drop.getValue()));
        return true;
    }

    /** Item name to signed change, from the hover lists of a "[Sacks]" message ("+64 Coal (Mining Sack)"). */
    static Map<String, Integer> parseHoverTexts(Collection<String> hoverTexts) {
        Map<String, Integer> deltas = new LinkedHashMap<>();
        for (String hover : hoverTexts) {
            // Lines without their own sign take it from the nearest "Added"/"Removed" heading.
            int sectionSign = 1;
            for (String line : hover.split("\n")) {
                if (line.contains("Removed")) sectionSign = -1;
                else if (line.contains("Added")) sectionSign = 1;
                Matcher m = ITEM_LINE.matcher(line);
                if (!m.matches()) continue;
                Integer count = Counts.parse(m.group(2));
                if (count == null || count == 0) continue;
                int sign = m.group(1).isEmpty() ? sectionSign : (m.group(1).equals("-") ? -1 : 1);
                deltas.merge(ItemNames.clean(m.group(3)), sign * count, Integer::sum);
            }
        }
        return deltas;
    }

    /** Collects the text of every show-text hover in the component tree, each distinct text once. */
    private static void collectHoverTexts(Component component, Set<String> out) {
        if (component.getStyle().getHoverEvent() instanceof HoverEvent.ShowText(Component value) && value != null) {
            out.add(value.getString());
        }
        for (Component sibling : component.getSiblings()) {
            collectHoverTexts(sibling, out);
        }
    }

}
