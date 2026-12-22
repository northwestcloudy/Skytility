package cloudy.autume.addition.dungeon;

import cloudy.autume.addition.compat.MinecraftClientCompat;
import cloudy.autume.addition.config.ConfigManager;
import cloudy.autume.addition.tracker.HypixelSessionTracker;
import cloudy.autume.addition.tracker.LocationTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;

import java.util.List;
import java.util.regex.Pattern;

/** One-to-one conversion of a player's ordinary left click in live F7/M7 terminals. */
public final class TerminalMiddleClick {
    private static final Pattern STARTS_WITH = Pattern.compile("^What starts with: '\\w'\\?$");
    private static final Pattern SELECT_COLOR = Pattern.compile("^Select all the [\\w ]+ items!$");
    private static final Pattern FLOOR_LOCATION = Pattern.compile(
            "^(?:[\\uE067⏣\\uE020ф]\\h*)?The\\h+Catacombs\\h*\\((E|[FM][1-7])\\)$");
    private static final Pattern INVISIBLE_FORMAT = Pattern.compile("\\p{Cf}");

    private TerminalMiddleClick() {
    }

    public enum LeftClick { UNCHANGED, SINGLE_LEFT, MIDDLE }

    public static LeftClick leftClickAction(AbstractContainerScreen<?> screen, Slot slot,
                                            int slotId, int button, ContainerInput input, boolean shiftDown) {
        if (!ConfigManager.get().dungeons.terminalMiddleClick
                || !HypixelSessionTracker.isSkyBlockConfirmed()
                || button != 0 || input != ContainerInput.PICKUP || shiftDown) return LeftClick.UNCHANGED;
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.player == null || client.level == null
                || client.gameMode == null || screen == null || slot == null
                || MinecraftClientCompat.screen(client) != screen
                || !(screen.getMenu() instanceof ChestMenu menu)
                || client.player.containerMenu != menu) return LeftClick.UNCHANGED;

        int containerSlots = menu.getRowCount() * 9;
        String title = screen.getTitle().getString();
        TerminalType type = terminalType(title, containerSlots);
        if (type.leftClick == LeftClick.UNCHANGED) return LeftClick.UNCHANGED;
        boolean containerSlot = slotId >= 0 && slotId < containerSlots
                && slot.index == slotId && menu.slots.get(slotId) == slot
                && slot.container == menu.getContainer();
        return leftClickAction(new ClickContext(ConfigManager.get().dungeons.terminalMiddleClick,
                HypixelSessionTracker.isSkyBlockConfirmed(), title,
                containerSlots, LocationTracker.liveTerminalRows(client), slotId, containerSlot,
                slot.hasItem(), menu.getCarried().isEmpty(), button, input, shiftDown));
    }

    static LeftClick leftClickAction(ClickContext context) {
        if (context == null || !context.enabled() || !context.skyBlockConfirmed()
                || context.button() != 0 || context.input() != ContainerInput.PICKUP
                || context.shiftDown() || !context.cursorEmpty() || !context.hasItem()
                || !context.containerSlot() || context.slotIndex() < 0
                || context.slotIndex() >= context.containerSlots()
                || !isSeventhFloor(context.scoreboardLines())) return LeftClick.UNCHANGED;
        return terminalType(context.title(), context.containerSlots()).leftClick;
    }

    public static boolean isTerminal(String title, int containerSlots) {
        return terminalType(title, containerSlots) != TerminalType.NONE;
    }

    static TerminalType terminalType(String rawTitle, int containerSlots) {
        String title = plain(rawTitle);
        TerminalType type = switch (title) {
            case "Click in order!" -> TerminalType.ORDER;
            case "Correct all the panes!" -> TerminalType.PANES;
            case "Change all to same color!" -> TerminalType.SAME_COLOR;
            case "Click the button on time!" -> TerminalType.MELODY;
            default -> STARTS_WITH.matcher(title).matches() ? TerminalType.NAME
                    : SELECT_COLOR.matcher(title).matches() ? TerminalType.COLOR : TerminalType.NONE;
        };
        return type.acceptsSize(containerSlots) ? type : TerminalType.NONE;
    }

    /** Uses current visible floor evidence, never a retained Party Finder selection. */
    static boolean isSeventhFloor(Iterable<String> scoreboardLines) {
        if (scoreboardLines == null) return false;
        String observed = null;
        for (String raw : scoreboardLines) {
            var matcher = FLOOR_LOCATION.matcher(INVISIBLE_FORMAT.matcher(plain(raw)).replaceAll("").strip());
            if (!matcher.matches()) continue;
            String floor = matcher.group(1);
            if (!floor.equals("F7") && !floor.equals("M7")) return false;
            if (observed != null && !observed.equals(floor)) return false;
            observed = floor;
        }
        return observed != null;
    }

    private static String plain(String value) {
        String stripped = ChatFormatting.stripFormatting(value == null ? "" : value);
        return stripped == null ? "" : stripped.replace('\u00a0', ' ').trim();
    }

    enum TerminalType {
        ORDER(LeftClick.MIDDLE, 36), NAME(LeftClick.MIDDLE, 45, 54), PANES(LeftClick.MIDDLE, 45),
        // Match uses the button to determine direction. Keep PICKUP/0 even with the toggle on.
        SAME_COLOR(LeftClick.SINGLE_LEFT, 45), MELODY(LeftClick.MIDDLE, 54),
        COLOR(LeftClick.UNCHANGED, 54), NONE(LeftClick.UNCHANGED);

        private final LeftClick leftClick;
        private final int[] sizes;

        TerminalType(LeftClick leftClick, int... sizes) {
            this.leftClick = leftClick;
            this.sizes = sizes;
        }

        boolean acceptsSize(int slots) {
            for (int size : sizes) {
                if (size == slots) return true;
            }
            return false;
        }
    }

    record ClickContext(boolean enabled, boolean skyBlockConfirmed, String title, int containerSlots,
                        List<String> scoreboardLines, int slotIndex, boolean containerSlot,
                        boolean hasItem, boolean cursorEmpty, int button, ContainerInput input,
                        boolean shiftDown) {
    }
}
