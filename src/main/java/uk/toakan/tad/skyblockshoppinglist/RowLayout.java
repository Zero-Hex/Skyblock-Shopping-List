package uk.toakan.tad.skyblockshoppinglist;

/**
 * Where a HUD row and its text sit inside a panel. Kept free of Minecraft so it can be tested: the widget measures
 * the text and passes the sizes in.
 */
final class RowLayout {
    /** Narrowest a row gets before deep rows stop moving right, so a narrow panel still shows some text. */
    static final int MIN_ROW_WIDTH = 40;

    private RowLayout() {}

    /** A row's indent from the panel's content edge and its width; together never wider than the content. */
    record Span(int indent, int width) {}

    /**
     * The row for a tree level: indented by {@code indent}, filling the rest of {@code contentWidth}. Rows never
     * reach past the content's right edge (the panel cuts off anything drawn there); in a panel too narrow for the
     * full indent, the indent shrinks so the row keeps at least {@link #MIN_ROW_WIDTH}.
     */
    static Span span(int contentWidth, int indent) {
        int width = Math.max(1, contentWidth);
        int minRow = Math.min(width, MIN_ROW_WIDTH);
        int shownIndent = Math.max(0, Math.min(indent, width - minRow));
        return new Span(shownIndent, width - shownIndent);
    }

    /**
     * Left edge of a row's text, from the row's left edge. The text may use {@code start} to {@code end} (past the
     * fold arrow, inside the row); left keeps it at {@code start}, centre puts it in the middle of the whole row
     * ({@code rowWidth}) unless that would cover the arrow or run past {@code end}, right ends it at {@code end}.
     * Text wider than the room starts at {@code start}.
     */
    static float textX(HudStyle.Align align, int rowWidth, int start, int end, float textWidth) {
        float latest = end - textWidth;
        float x = switch (align == null ? HudStyle.Align.LEFT : align) {
            case LEFT -> start;
            case CENTRE -> Math.min((rowWidth - textWidth) / 2f, latest);
            case RIGHT -> latest;
        };
        return Math.max(start, x);
    }
}
