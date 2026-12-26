package cloudy.autume.addition.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/** Pure responsive layout used by the chat-screen channel row. */
public final class ChatChannelLayout {
    public static final int HEIGHT = 16;
    public static final int GAP = 2;
    private static final int MINIMUM_WIDTH = 18;

    private ChatChannelLayout() {
    }

    public static List<Slot> calculate(int inputX, int inputY, int inputWidth,
                                      List<ChatChannel> channels,
                                      ToIntFunction<ChatChannel> preferredWidth,
                                      ToIntFunction<ChatChannel> compactWidth) {
        if (inputWidth <= 0 || inputY < 2 + HEIGHT + GAP
                || channels == null || channels.isEmpty()) return List.of();
        int[] widths = new int[channels.size()];
        long total = measure(channels, preferredWidth, widths);
        boolean compact = total > inputWidth;
        if (compact) total = measure(channels, compactWidth, widths);
        if (total > inputWidth || inputX + total > Integer.MAX_VALUE) return List.of();

        int x = inputX;
        int y = inputY - HEIGHT - GAP;
        List<Slot> result = new ArrayList<>(channels.size());
        for (ChatChannel channel : channels) {
            int width = widths[result.size()];
            result.add(new Slot(channel, x, y, width, HEIGHT, compact));
            x += width + GAP;
        }
        return List.copyOf(result);
    }

    private static long measure(List<ChatChannel> channels, ToIntFunction<ChatChannel> width, int[] widths) {
        long result = (long) GAP * (channels.size() - 1);
        int index = 0;
        for (ChatChannel channel : channels) {
            int measured = Math.max(MINIMUM_WIDTH, width.applyAsInt(channel));
            widths[index++] = measured;
            result += measured;
        }
        return result;
    }

    public record Slot(ChatChannel channel, int x, int y, int width, int height,
                       boolean compact) {
    }
}
