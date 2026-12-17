package uk.toakan.tad.skyblockshoppinglist;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Gems from Pristine procs ("PRISTINE! You found ❈ Flawed Amethyst Gemstone x2!") go straight into the Gemstones
 * Sack. They are counted from that message, as the "[Sacks]" summary may leave them out. In case a later summary
 * does list them, the amounts counted here are taken off the next summaries' gains for the same gem, so nothing
 * is counted twice.
 */
final class PristineDrops {
    /**
     * "PRISTINE! You found ❈ Flawed Amethyst Gemstone x2!". Player chat always starts with the sender's name or a
     * channel prefix, so a player typing "PRISTINE! ..." can't match.
     */
    private static final Pattern MESSAGE = Pattern.compile("^PRISTINE! You found (.+? Gemstone)(?: x([\\d,]+))?!$");
    /** How long a counted drop may still turn up in a "[Sacks]" summary (each covers the last 30s). */
    static final long MATCH_WINDOW_MS = 65_000;

    private record Drop(String key, long at, int[] left) {}

    private final Deque<Drop> pending = new ArrayDeque<>();

    /** The gem name and amount of a Pristine message, or null if {@code text} isn't one. */
    static Map.Entry<String, Integer> parse(String text) {
        Matcher m = MESSAGE.matcher(text.strip());
        if (!m.matches()) return null;
        Integer count = m.group(2) == null ? Integer.valueOf(1) : Counts.parse(m.group(2));
        if (count == null || count <= 0) return null;
        return Map.entry(ItemNames.clean(m.group(1)), count);
    }

    /** Remembers a drop that was just counted, so a later "[Sacks]" summary listing it isn't counted again. */
    synchronized void counted(String name, int amount, long now) {
        expire(now);
        pending.addLast(new Drop(ItemNames.normalize(name), now, new int[] {amount}));
    }

    /**
     * {@code deltas} from a "[Sacks]" summary, less the gems already counted from Pristine messages. Items whose
     * whole gain was already counted are left out.
     */
    synchronized Map<String, Integer> discount(Map<String, Integer> deltas, long now) {
        expire(now);
        if (pending.isEmpty()) return deltas;
        Map<String, Integer> out = new LinkedHashMap<>();
        deltas.forEach((name, delta) -> {
            int left = delta;
            if (left > 0) {
                String key = ItemNames.normalize(name);
                for (Drop drop : pending) {
                    if (left == 0) break;
                    if (!drop.key.equals(key) || drop.left[0] == 0) continue;
                    int taken = Math.min(left, drop.left[0]);
                    drop.left[0] -= taken;
                    left -= taken;
                }
            }
            if (left != 0) out.put(name, left);
        });
        pending.removeIf(drop -> drop.left[0] == 0);
        return out;
    }

    private void expire(long now) {
        for (Iterator<Drop> it = pending.iterator(); it.hasNext(); ) {
            if (now - it.next().at > MATCH_WINDOW_MS) it.remove();
            else break;
        }
    }
}
