package cloudy.autume.addition.dungeon;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class OrderTerminalTooltipTest {
    private static final String ORDER = "Click in order!";

    @Test
    void onlyOrderNeedsFloorEvidence() {
        var policy = new OrderTerminalTooltip();
        for (var title : List.of("Correct all the panes!", "Change all to same color!",
                "Select all the BLUE items!", "Click the button on time!", "What starts with: 'A'?",
                "Ultrasequencer (Metaphysical)", "Click in order! extra", "Chest", "Bank", "")) {
            assertFalse(policy.matches(title, 1, () -> fail("Unexpected sidebar read for " + title)));
        }
    }

    @Test
    void usesLiveFloorOnlyAndDoesNotRetainStaleEvidence() {
        var policy = new OrderTerminalTooltip();
        assertTrue(policy.matches("§a" + ORDER + "§r", 0, () -> List.of("⏣ The Catacombs (F7)")));
        assertTrue(policy.matches(ORDER, 0, () -> fail("Repeated scan within one tick")));
        assertFalse(policy.matches(ORDER, 1, List::of));
        assertFalse(policy.matches(ORDER, 2, () -> List.of("The Catacombs (F6)")));
        assertFalse(policy.matches(ORDER, 3, () -> List.of("The Catacombs (F7)", "The Catacombs (M7)")));
        assertTrue(policy.matches(ORDER, 4, () -> List.of("§7ф The Catacombs (M7)")));
        assertFalse(new OrderTerminalTooltip().matches(ORDER, 4, List::of));
    }
}
