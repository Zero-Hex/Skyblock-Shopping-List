package uk.toakan.tad.skyblockshoppinglist;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Where HUD rows and their text sit: never past the panel's edge, whatever the alignment. */
class RowLayoutTest {
    @Test
    void narrowPanelRowsStayInsideIt() {
        // An 80-wide side panel with 4 padding has 72 for rows; rows used to be 100 wide, so their text ran past
        // the panel's edge and was cut off.
        RowLayout.Span span = RowLayout.span(72, 0);
        assertEquals(0, span.indent());
        assertEquals(72, span.width());
    }

    @Test
    void indentedRowsEndAtTheSameEdge() {
        RowLayout.Span span = RowLayout.span(240, 30);
        assertEquals(30, span.indent());
        assertEquals(210, span.width());
    }

    @Test
    void deepRowsInANarrowPanelKeepSomeRoom() {
        RowLayout.Span span = RowLayout.span(72, 60);
        assertEquals(72 - RowLayout.MIN_ROW_WIDTH, span.indent());
        assertEquals(RowLayout.MIN_ROW_WIDTH, span.width());
        assertEquals(72, span.indent() + span.width());
    }

    @Test
    void tinyPanelStillGetsARow() {
        RowLayout.Span span = RowLayout.span(0, 10);
        assertEquals(0, span.indent());
        assertEquals(1, span.width());
    }

    @Test
    void leftTextStartsPastTheArrow() {
        assertEquals(14f, RowLayout.textX(HudStyle.Align.LEFT, 200, 14, 200, 80f));
    }

    @Test
    void centredTextSitsInTheMiddleOfTheRow() {
        assertEquals(60f, RowLayout.textX(HudStyle.Align.CENTRE, 200, 6, 195, 80f));
    }

    @Test
    void centredTextNeverCoversTheArrowOrPassesTheEnd() {
        // Wide text would centre at 10, over the arrow (ends at 25): it starts after the arrow instead.
        assertEquals(25f, RowLayout.textX(HudStyle.Align.CENTRE, 200, 25, 195, 180f));
        // It fits between 25 and 195, so it doesn't pass the end either.
        float x = RowLayout.textX(HudStyle.Align.CENTRE, 200, 25, 195, 170f);
        assertTrue(x >= 25f && x + 170f <= 195f);
    }

    @Test
    void rightTextEndsAtTheEnd() {
        assertEquals(115f, RowLayout.textX(HudStyle.Align.RIGHT, 200, 6, 195, 80f));
    }

    @Test
    void textWiderThanTheRoomStartsAtTheStart() {
        for (HudStyle.Align align : HudStyle.Align.values()) {
            assertEquals(6f, RowLayout.textX(align, 100, 6, 95, 150f), align.name());
        }
    }
}
