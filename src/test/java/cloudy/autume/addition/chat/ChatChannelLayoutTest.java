package cloudy.autume.addition.chat;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ChatChannelLayoutTest {
    @Test
    void preferredLayoutAnchorsAboveInputAndStaysInsideItsWidth() {
        List<ChatChannelLayout.Slot> slots = ChatChannelLayout.calculate(
                4, 188, 312, ChatChannel.visibleChannels(false), channel -> 40, channel -> 20);

        assertEquals(4, slots.size());
        assertFalse(slots.getFirst().compact());
        assertEquals(4, slots.getFirst().x());
        assertEquals(170, slots.getFirst().y());
        assertTrue(slots.getLast().x() + slots.getLast().width() <= 316);
    }

    @Test
    void compactLayoutKeepsOfficerOrderAndNeverOverflows() {
        List<ChatChannelLayout.Slot> slots = ChatChannelLayout.calculate(
                8, 100, 108, ChatChannel.visibleChannels(true), channel -> 40, channel -> 20);

        assertEquals(5, slots.size());
        assertTrue(slots.getFirst().compact());
        assertEquals(ChatChannel.OFFICER, slots.get(3).channel());
        assertEquals(ChatChannel.COOP, slots.get(4).channel());
        assertTrue(slots.getLast().x() + slots.getLast().width() <= 116);
    }

    @Test
    void impossiblyNarrowInputHidesTheWholeRowInsteadOfClipping() {
        assertEquals(List.of(), ChatChannelLayout.calculate(
                4, 20, 60, ChatChannel.visibleChannels(false), channel -> 40, channel -> 18));
    }

    @Test
    void measuresEachVisibleLabelOnlyOncePerStyle() {
        var channels = ChatChannel.visibleChannels(true);
        int[] counts = new int[2];
        var regular = ChatChannelLayout.calculate(0, 100, 208, channels,
                channel -> { counts[0]++; return 40; }, channel -> { counts[1]++; return 20; });
        assertEquals(5, regular.size());
        assertEquals(5, counts[0]);
        assertEquals(0, counts[1]);

        var compact = ChatChannelLayout.calculate(0, 100, 108, channels,
                channel -> { counts[0]++; return 40; }, channel -> { counts[1]++; return 20; });
        assertEquals(5, compact.size());
        assertEquals(10, counts[0]);
        assertEquals(5, counts[1]);
    }

    @Test
    void hidesWhenAButtonWouldOverlapInputOrWidthAdditionOverflows() {
        var channels = ChatChannel.visibleChannels(false);
        assertTrue(ChatChannelLayout.calculate(0, 19, 312, channels, c -> 40, c -> 20).isEmpty());
        assertTrue(ChatChannelLayout.calculate(0, 20, 312, channels,
                c -> Integer.MAX_VALUE, c -> Integer.MAX_VALUE).isEmpty());
        assertEquals(4, ChatChannelLayout.calculate(0, 20, 78, channels,
                c -> 40, c -> 18).size());
    }

    @Test
    void appliesSlotCoordinatesAndDimensionsToWidgetInTheCorrectOrder() {
        ChatChannelLayout.Slot slot = new ChatChannelLayout.Slot(
                ChatChannel.PARTY, 7, 151, 42, ChatChannelLayout.HEIGHT, false);
        ChatChannelButton button = new ChatChannelButton(ChatChannel.PARTY, ignored -> {
        });

        button.applyLayout(slot);

        assertEquals(7, button.getX());
        assertEquals(151, button.getY());
        assertEquals(42, button.getWidth());
        assertEquals(ChatChannelLayout.HEIGHT, button.getHeight());
    }
}
