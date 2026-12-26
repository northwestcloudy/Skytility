package cloudy.autume.addition.dungeon;

import net.minecraft.world.inventory.ContainerInput;
import org.junit.jupiter.api.Test;

import java.util.List;

import static cloudy.autume.addition.dungeon.TerminalMiddleClick.ClickAction.MIDDLE;
import static cloudy.autume.addition.dungeon.TerminalMiddleClick.ClickAction.SINGLE_LEFT;
import static cloudy.autume.addition.dungeon.TerminalMiddleClick.ClickAction.UNCHANGED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class TerminalMiddleClickTest {
    private static final Terminal MATCH = new Terminal("Change all to same color!", 45,
            TerminalMiddleClick.TerminalType.SAME_COLOR);
    private static final List<String> F7 = List.of("SKYBLOCK", "⏣ The Catacombs (F7)");
    private static final List<String> M7 = List.of("SKYBLOCK", "⏣ The Catacombs (M7)");

    @Test
    void recognizesEachMiddleClickTerminalAndItsRealContainerSize() {
        for (Terminal terminal : middleClickTerminals()) {
            assertEquals(terminal.type(), TerminalMiddleClick.terminalType(
                    terminal.title(), terminal.slots()), terminal.title());
            assertEquals(MIDDLE, TerminalMiddleClick.clickAction(context(terminal, F7)), terminal.title());
        }
    }

    @Test
    void supportsTheSameFourMiddleClickTerminalsOnMasterModeSeven() {
        for (Terminal terminal : middleClickTerminals()) {
            assertEquals(MIDDLE, TerminalMiddleClick.clickAction(context(terminal, M7)), terminal.title());
        }
    }

    @Test
    void identifiesSelectColorButNeverConvertsIt() {
        for (String title : List.of("Select all the BLUE items!", "Select all the RED items!",
                "Select all the LIGHT BLUE items!")) {
            Terminal terminal = new Terminal(title, 54, TerminalMiddleClick.TerminalType.COLOR);
            assertEquals(TerminalMiddleClick.TerminalType.COLOR,
                    TerminalMiddleClick.terminalType(title, 54));
            assertEquals(UNCHANGED, TerminalMiddleClick.clickAction(context(terminal, F7)), title);
            assertEquals(UNCHANGED, TerminalMiddleClick.clickAction(context(terminal, M7)), title);
        }
    }

    @Test
    void matchKeepsBothDirectionsAcrossTheWholeGrid() {
        assertTrue(TerminalMiddleClick.isTerminal(MATCH.title(), MATCH.slots()));
        assertEquals(MATCH.type(), TerminalMiddleClick.terminalType("§a" + MATCH.title() + "§r", 45));
        for (var floor : List.of(F7, M7)) {
            var base = context(MATCH, floor);
            for (int slot : List.of(12, 13, 14, 21, 22, 23, 30, 31, 32)) {
                assertEquals(SINGLE_LEFT, action(base, true, true, slot, true, true, true, 0, ContainerInput.PICKUP, false));
                assertEquals(UNCHANGED, action(base, true, true, slot, true, true, true, 1, ContainerInput.PICKUP, false));
            }
        }
    }

    @Test
    void matchDoesNotChangeDoubleClicksOutsideEligibleLeftPresses() {
        var base = context(MATCH, F7);
        assertEquals(UNCHANGED, action(base, false, true, 22, true, true, true, 0, ContainerInput.PICKUP, false));
        assertEquals(UNCHANGED, action(base, true, false, 22, true, true, true, 0, ContainerInput.PICKUP, false));
        assertEquals(UNCHANGED, action(base, true, true, 22, true, true, true, 0, ContainerInput.PICKUP, true));
        assertEquals(UNCHANGED, action(base, true, true, 22, true, true, false, 0, ContainerInput.PICKUP, false));
        assertEquals(UNCHANGED, action(base, true, true, 45, false, true, true, 0, ContainerInput.PICKUP, false));
        assertEquals(UNCHANGED, action(base, true, true, 22, true, true, true, 2, ContainerInput.CLONE, false));
        assertEquals(UNCHANGED, TerminalMiddleClick.clickAction(context(MATCH, List.of("The Catacombs (M6)"))));
        assertEquals(UNCHANGED, TerminalMiddleClick.clickAction(context(MATCH, List.of())));
        assertFalse(TerminalMiddleClick.isTerminal(MATCH.title(), 54));
    }

    @Test
    void acceptsTheNameTerminalWithDifferentRequestedLetters() {
        for (String letter : List.of("A", "Z", "a")) {
            String title = "What starts with: '" + letter + "'?";
            for (int slots : List.of(45, 54)) {
                assertEquals(TerminalMiddleClick.TerminalType.NAME, TerminalMiddleClick.terminalType(title, slots));
            }
        }
    }

    @Test
    void sixRowNameConvertsThroughTheLastUpperSlotOnly() {
        var name = new Terminal("What starts with: 'A'?", 54, TerminalMiddleClick.TerminalType.NAME);
        for (var floor : List.of(F7, M7)) {
            var base = context(name, floor);
            assertEquals(MIDDLE, action(base, true, true, 53, true, true, true, 0, ContainerInput.PICKUP, false));
            assertEquals(UNCHANGED, action(base, true, true, 54, true, true, true, 0, ContainerInput.PICKUP, false));
        }
    }

    @Test
    void stripsFormattingCodesWithoutChangingTheTitleMeaning() {
        assertEquals(TerminalMiddleClick.TerminalType.ORDER,
                TerminalMiddleClick.terminalType("§aClick in order!§r", 36));
        assertEquals(TerminalMiddleClick.TerminalType.COLOR,
                TerminalMiddleClick.terminalType("§eSelect all the BLUE items!", 54));
    }

    @Test
    void rejectsTheRightTitleInAContainerWithTheWrongSize() {
        for (Terminal terminal : middleClickTerminals()) {
            for (int slots : List.of(9, 27, 36, 45, 54, 90)) {
                if (slots == terminal.slots() || terminal.type() == TerminalMiddleClick.TerminalType.NAME && slots == 54) continue;
                assertEquals(TerminalMiddleClick.TerminalType.NONE,
                        TerminalMiddleClick.terminalType(terminal.title(), slots),
                        terminal.title() + " / " + slots);
            }
        }
    }

    @Test
    void rejectsPrefixesSuffixesAndLookalikeUnrelatedMenuTitles() {
        for (String title : List.of("Terminal", "Color", "Same Color", "Order",
                "Party Finder", "Group Builder", "Click in order! extra",
                "Warning: Click in order!", "Change all to same colour!",
                "What starts with: 'AB'?", "What starts with: A?")) {
            for (int slots : List.of(36, 45, 54)) {
                assertEquals(TerminalMiddleClick.TerminalType.NONE,
                        TerminalMiddleClick.terminalType(title, slots), title);
            }
        }
    }

    @Test
    void acceptsOnlyCurrentSeventhFloorLocationEvidence() {
        assertTrue(TerminalMiddleClick.isSeventhFloor(F7));
        assertTrue(TerminalMiddleClick.isSeventhFloor(M7));
        assertTrue(TerminalMiddleClick.isSeventhFloor(List.of("The Catacombs (F7)")));
        assertTrue(TerminalMiddleClick.isSeventhFloor(List.of("The Catacombs (M7)")));
    }

    @Test
    void readsTheKnownLocationMarkersAndColorFormatting() {
        for (String marker : List.of("⏣", "\uE067", "\uE020", "ф")) {
            assertTrue(TerminalMiddleClick.isSeventhFloor(
                    List.of("§7" + marker + " §cThe Catacombs §7(F7)")), marker);
        }
    }

    @Test
    void invisibleFormattingAndHorizontalSpacingDoNotBreakTheFloor() {
        assertTrue(TerminalMiddleClick.isSeventhFloor(List.of("\u200b⏣\u202fThe\u00a0Cata\u200bcombs  (F7)")));
        assertTrue(TerminalMiddleClick.isSeventhFloor(List.of("§7\uE067 The Catacombs\u2009(M7)§r")));
        assertFalse(TerminalMiddleClick.isSeventhFloor(List.of("Queued:\u200b The Catacombs (F7)")));
    }

    @Test
    void doesNotUsePartyFinderQueueOrArbitraryFloorMentionsAsRunEvidence() {
        for (List<String> lines : List.of(
                List.of("Queued: The Catacombs", "Tier: Floor VII"),
                List.of("Queued: Master Mode The Catacombs", "Tier: Floor VII"),
                List.of("F7"), List.of("M7"),
                List.of("Party > Player: The Catacombs (F7)"),
                List.of("⏣ Dungeon Hub", "Selected Floor: F7"),
                List.of("Some text The Catacombs (F7)"))) {
            assertFalse(TerminalMiddleClick.isSeventhFloor(lines), lines.toString());
        }
    }

    @Test
    void refusesOtherFloorsAndUnknownCurrentLocations() {
        for (String floor : List.of("F1", "F6", "M1", "M6", "F8", "M8", "E")) {
            List<String> lines = List.of("SKYBLOCK", "⏣ The Catacombs (" + floor + ")");
            assertFalse(TerminalMiddleClick.isSeventhFloor(lines), floor);
            assertEquals(UNCHANGED, TerminalMiddleClick.clickAction(context(middleClickTerminals().getFirst(), lines)), floor);
        }
        assertFalse(TerminalMiddleClick.isSeventhFloor(List.of()));
        assertFalse(TerminalMiddleClick.isSeventhFloor(List.of("SKYBLOCK", "⏣ The Catacombs")));
    }

    @Test
    void conflictingLiveFloorRowsCannotAuthorizeConversion() {
        for (List<String> lines : List.of(
                List.of("⏣ The Catacombs (F7)", "⏣ The Catacombs (F6)"),
                List.of("⏣ The Catacombs (F7)", "⏣ The Catacombs (M7)"),
                List.of("⏣ The Catacombs (M7)", "⏣ The Catacombs (M6)"),
                List.of("⏣ The Catacombs (E)", "⏣ The Catacombs (F7)"))) {
            assertFalse(TerminalMiddleClick.isSeventhFloor(lines), lines.toString());
            assertEquals(UNCHANGED, TerminalMiddleClick.clickAction(context(middleClickTerminals().getFirst(), lines)));
        }
    }

    @Test
    void repeatedIdenticalLocationRowsDoNotBecomeAFalseConflict() {
        assertTrue(TerminalMiddleClick.isSeventhFloor(
                List.of("⏣ The Catacombs (F7)", "The Catacombs (F7)")));
    }

    @Test
    void disabledToggleLeavesTheClickUnchanged() {
        var base = context(middleClickTerminals().getFirst(), F7);
        assertEquals(UNCHANGED, action(base, false, true, 10, true, true, true,
                0, ContainerInput.PICKUP, false));
    }

    @Test
    void unconfirmedSkyBlockSessionCannotConvertTheClick() {
        var base = context(middleClickTerminals().getFirst(), F7);
        assertEquals(UNCHANGED, action(base, true, false, 10, true, true, true,
                0, ContainerInput.PICKUP, false));
    }

    @Test
    void limitsConversionToARealSlotInsideTheUpperTerminalContainer() {
        var base = context(middleClickTerminals().getFirst(), F7);
        for (int slot : List.of(-999, -1, base.containerSlots(), base.containerSlots() + 35)) {
            assertEquals(UNCHANGED, action(base, true, true, slot, true, true, true,
                    0, ContainerInput.PICKUP, false), Integer.toString(slot));
        }
        assertEquals(UNCHANGED, action(base, true, true, 10, false, true, true,
                0, ContainerInput.PICKUP, false));
    }

    @Test
    void doesNotConvertAnEmptySlotOrAnItemCarriedByTheCursor() {
        var base = context(middleClickTerminals().getFirst(), F7);
        assertEquals(UNCHANGED, action(base, true, true, 10, true, false, true,
                0, ContainerInput.PICKUP, false));
        assertEquals(UNCHANGED, action(base, true, true, 10, true, true, false,
                0, ContainerInput.PICKUP, false));
    }

    @Test
    void nameConvertsBothButtonsOnBothFloorsAndBothLayouts() {
        for (var floor : List.of(F7, M7)) {
            for (int size : List.of(45, 54)) {
                for (String title : List.of("What starts with: 'A'?", "§bWhat starts with: 'Z'?§r",
                        "What\u00a0starts\u200b with:\u202f'a'?")) {
                    var base = context(new Terminal(title, size, TerminalMiddleClick.TerminalType.NAME), floor);
                    for (int slot : List.of(0, 10, size - 1)) {
                        for (int button : List.of(0, 1)) {
                            assertEquals(MIDDLE, action(base, true, true, slot, true, true, true,
                                    button, ContainerInput.PICKUP, false), title);
                        }
                    }
                }
            }
        }
    }

    @Test
    void nameRightClickRequiresTheSameSessionSlotAndInputGuardsAsLeftClick() {
        var name = new Terminal("What starts with: 'A'?", 54, TerminalMiddleClick.TerminalType.NAME);
        var base = context(name, M7);
        assertEquals(UNCHANGED, action(base, false, true, 10, true, true, true, 1, ContainerInput.PICKUP, false));
        assertEquals(UNCHANGED, action(base, true, false, 10, true, true, true, 1, ContainerInput.PICKUP, false));
        assertEquals(UNCHANGED, action(base, true, true, 10, false, true, true, 1, ContainerInput.PICKUP, false));
        assertEquals(UNCHANGED, action(base, true, true, 10, true, false, true, 1, ContainerInput.PICKUP, false));
        assertEquals(UNCHANGED, action(base, true, true, 10, true, true, false, 1, ContainerInput.PICKUP, false));
        assertEquals(UNCHANGED, action(base, true, true, 10, true, true, true, 1, ContainerInput.PICKUP, true));
        for (int slot : List.of(-999, -1, 54, 55)) {
            assertEquals(UNCHANGED, action(base, true, true, slot, true, true, true, 1, ContainerInput.PICKUP, false));
        }
        for (var input : ContainerInput.values()) {
            if (input != ContainerInput.PICKUP) {
                assertEquals(UNCHANGED, action(base, true, true, 10, true, true, true, 1, input, false));
            }
        }
        assertEquals(UNCHANGED, action(context(name, List.of("The Catacombs (F6)")), true, true, 10,
                true, true, true, 1, ContainerInput.PICKUP, false));
    }

    @Test
    void onlyNameCanConvertRightClicksAndOtherMouseButtonsNeverConvert() {
        for (Terminal terminal : middleClickTerminals()) {
            var base = context(terminal, F7);
            for (int button : List.of(-1, 1, 2, 3, 4)) {
                if (button == 1 && terminal.type() == TerminalMiddleClick.TerminalType.NAME) continue;
                assertEquals(UNCHANGED, action(base, true, true, 10, true, true, true,
                        button, ContainerInput.PICKUP, false), terminal.title() + " button " + button);
            }
        }
        for (String title : List.of("Name", "What starts with: 'AB'?", "Select all the RED items!")) {
            var base = context(new Terminal(title, 54, TerminalMiddleClick.TerminalType.NONE), F7);
            assertEquals(UNCHANGED, action(base, true, true, 10, true, true, true, 1, ContainerInput.PICKUP, false));
        }
    }

    @Test
    void onlyOrdinaryPickupInputIsEligible() {
        var base = context(middleClickTerminals().getFirst(), F7);
        for (ContainerInput input : ContainerInput.values()) {
            if (input == ContainerInput.PICKUP) continue;
            assertEquals(UNCHANGED, action(base, true, true, 10, true, true, true,
                    0, input, false), input.name());
        }
    }

    @Test
    void shiftModifierRemainsUnchangedEvenIfAnInputIsReportedAsPickup() {
        var base = context(middleClickTerminals().getFirst(), F7);
        assertEquals(UNCHANGED, action(base, true, true, 10, true, true, true,
                0, ContainerInput.PICKUP, true));
    }

    @Test
    void melodyMappingDoesNotChooseTheButtonOrTheTimingForThePlayer() {
        var terminal = new Terminal("Click the button on time!", 54,
                TerminalMiddleClick.TerminalType.MELODY);
        var base = context(terminal, F7);
        for (int slot : List.of(0, 16, 25, 34, 43, 53)) {
            assertEquals(MIDDLE, action(base, true, true, slot, true, true, true,
                    0, ContainerInput.PICKUP, false), Integer.toString(slot));
        }
    }

    private static TerminalMiddleClick.ClickContext context(Terminal terminal, List<String> lines) {
        return new TerminalMiddleClick.ClickContext(true, true, terminal.title(), terminal.slots(),
                lines, 10, true, true, true, 0, ContainerInput.PICKUP, false);
    }

    private static TerminalMiddleClick.ClickAction action(
            TerminalMiddleClick.ClickContext base, boolean enabled, boolean skyBlockConfirmed, int slotIndex,
            boolean containerSlot, boolean hasItem, boolean cursorEmpty, int button, ContainerInput input,
            boolean shiftDown) {
        return TerminalMiddleClick.clickAction(new TerminalMiddleClick.ClickContext(
                enabled, skyBlockConfirmed, base.title(), base.containerSlots(), base.scoreboardLines(),
                slotIndex, containerSlot, hasItem, cursorEmpty, button, input, shiftDown));
    }

    private static List<Terminal> middleClickTerminals() {
        return List.of(
                new Terminal("Click in order!", 36, TerminalMiddleClick.TerminalType.ORDER),
                new Terminal("What starts with: 'A'?", 45, TerminalMiddleClick.TerminalType.NAME),
                new Terminal("Correct all the panes!", 45, TerminalMiddleClick.TerminalType.PANES),
                new Terminal("Click the button on time!", 54, TerminalMiddleClick.TerminalType.MELODY));
    }

    private record Terminal(String title, int slots, TerminalMiddleClick.TerminalType type) {
    }
}
