package cloudy.autume.addition.dungeon;

import cloudy.autume.addition.compat.MinecraftClientCompat;
import cloudy.autume.addition.tracker.HypixelSessionTracker;
import cloudy.autume.addition.tracker.LocationTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;

import java.util.function.Supplier;

/** Per-screen hover policy, independent of click conversion and resource packs. */
public final class OrderTerminalTooltip {
    private long checkedTick = Long.MIN_VALUE;
    private boolean seventhFloor;

    public boolean hide(AbstractContainerScreen<?> screen, Slot slot) {
        if (slot == null || !(screen.getMenu() instanceof ChestMenu menu)
                || menu.getRowCount() != 4 || slot.container != menu.getContainer()
                || slot.index < 0 || slot.index >= 36 || menu.slots.get(slot.index) != slot
                || !slot.hasItem() || !HypixelSessionTracker.isSkyBlockConfirmed()) return false;

        Minecraft client = Minecraft.getInstance();
        if (client == null || client.level == null || client.player == null
                || MinecraftClientCompat.screen(client) != screen || client.player.containerMenu != menu) {
            return false;
        }
        return matches(screen.getTitle().getString(), client.level.getGameTime(),
                () -> LocationTracker.liveTerminalRows(client));
    }

    // Only scan the live sidebar for Order, at most once per game tick on this screen.
    boolean matches(String title, long tick, Supplier<? extends Iterable<String>> rows) {
        if (TerminalMiddleClick.terminalType(title, 36) != TerminalMiddleClick.TerminalType.ORDER) return false;
        if (checkedTick != tick) {
            seventhFloor = TerminalMiddleClick.isSeventhFloor(rows.get());
            checkedTick = tick;
        }
        return seventhFloor;
    }
}
