package cloudy.autume.addition.dungeon;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DungeonQueueAdmissionContextTest {
    private static final DungeonFloor F7 = new DungeonFloor("F7");

    @Test
    void readsAQueuedScoreboardOnlyOnce() {
        DungeonQueueAdmissionContext context = new DungeonQueueAdmissionContext();
        var rows = List.of("Queued: The Catacombs", "Tier: Floor VII").iterator();
        context.update(() -> rows);
        assertTrue(context.allows(F7));
    }

    @Test
    void invalidOrConflictingTiersCannotReuseThePreviousFloor() {
        for (List<String> rows : List.of(
                List.of("Tier: Floor 17"),
                List.of("Tier: Floor VIII"),
                List.of("Tier: Floor VI", "Tier: Floor VII"),
                List.of("Queued: Master Mode The Catacombs", "Tier: Floor VII"),
                List.of("Tier: Floor VII", "⏣ The Catacombs (F7)"))) {
            var context = new DungeonQueueAdmissionContext();
            context.update(List.of("Queued: The Catacombs", "Tier: Floor VII"));
            var mixed = new java.util.ArrayList<>(rows);
            mixed.add("Queued: The Catacombs");
            context.update(mixed);
            assertFalse(context.allows(F7), mixed.toString());
            assertFalse(context.allows(new DungeonFloor("M7")), mixed.toString());
        }
    }

    @Test
    void ownListingIsAllowedInHubAndWhileMatchingQueueIsVisible() {
        DungeonQueueAdmissionContext context = new DungeonQueueAdmissionContext();

        context.update(List.of("SKYBLOCK", "Dungeon Hub"));
        assertTrue(context.allows(F7));
        long hubGeneration = context.generation();

        context.update(List.of("SKYBLOCK", "Queued: The Catacombs", "Tier: Floor VII"));
        assertTrue(context.allows(F7));
        assertTrue(context.unchanged(hubGeneration));
        assertFalse(context.allows(new DungeonFloor("F6")));

        context.update(List.of("SKYBLOCK", "Queued: The Catacombs"));
        assertTrue(context.allows(F7));
        context.update(List.of("SKYBLOCK", "Queued: Master Mode The Catacombs"));
        assertFalse(context.allows(F7));
    }

    @Test
    void queueDeparturePermanentlyInvalidatesTheOldAdmissionContext() {
        DungeonQueueAdmissionContext context = new DungeonQueueAdmissionContext();
        context.update(List.of("SKYBLOCK", "Queued: The Catacombs", "Tier: Floor VII"));
        long queuedGeneration = context.generation();

        context.update(List.of("SKYBLOCK", "Dungeon Hub"));

        assertFalse(context.allows(F7));
        assertNotEquals(queuedGeneration, context.generation());
    }

    @Test
    void aFreshLiveObservationOverridesAnEarlierCachedAllowDecision() {
        DungeonQueueAdmissionContext context = new DungeonQueueAdmissionContext();
        context.update(List.of("SKYBLOCK", "Dungeon Hub"));
        long capturedGeneration = context.generation();
        assertTrue(context.allows(F7));

        // This models the final guard reading vanilla's live scoreboard before
        // the slower periodic cache has refreshed.
        context.update(List.of("SKYBLOCK", "The Catacombs (F7)", "Cleared: 0%"));

        assertFalse(context.unchanged(capturedGeneration));
        assertFalse(context.allows(F7));
    }

    @Test
    void activeDungeonAndPartialScoreboardsNeverAuthorizeAKick() {
        DungeonQueueAdmissionContext context = new DungeonQueueAdmissionContext();
        context.update(List.of("SKYBLOCK", "Dungeon Hub"));
        long hubGeneration = context.generation();

        context.update(List.of("SKYBLOCK", "The Catacombs (F7)", "Cleared: 0%"));
        assertFalse(context.allows(F7));
        assertNotEquals(hubGeneration, context.generation());

        context.reset();
        context.update(List.of());
        assertFalse(context.allows(F7));
    }

    @Test
    void activeDungeonEvidenceWinsDuringAMixedScoreboardTransition() {
        DungeonQueueAdmissionContext context = new DungeonQueueAdmissionContext();
        context.update(List.of("Queued: The Catacombs", "Tier: Floor VII"));
        long queuedGeneration = context.generation();

        context.update(List.of("Queued: The Catacombs", "Tier: Floor VII",
                "The Catacombs (F7)", "Cleared: 0%"));

        assertFalse(context.allows(F7));
        assertNotEquals(queuedGeneration, context.generation());
    }

    @Test
    void aNewVisibleQueueStartsANewSafeContextAfterDeparture() {
        DungeonQueueAdmissionContext context = new DungeonQueueAdmissionContext();
        context.update(List.of("Queued: The Catacombs", "Tier: Floor VII"));
        context.update(List.of("The Catacombs (F7)", "Cleared: 0%"));
        long departedGeneration = context.generation();

        context.update(List.of("Queued: The Catacombs", "Tier: Floor VII"));

        assertTrue(context.allows(F7));
        assertNotEquals(departedGeneration, context.generation());
    }

    @Test
    void spacingChangesDoNotDropAValidQueueOrMergeDifferentTiers() {
        for (String gap : List.of("  ", "\t", "\u00a0", "\u1680", "\u180e", "\u2000", "\u2001", "\u2002",
                "\u2003", "\u2004", "\u2005", "\u2006", "\u2007", "\u2008", "\u2009", "\u200a",
                "\u202f", "\u205f", "\u3000", " \u200b\u2009 ")) {
            var queue = new DungeonQueueAdmissionContext();
            queue.update(List.of("Queued: The Catacombs", "Tier: Floor VII"));
            long generation = queue.generation();
            String tier = "Tier:" + gap + "Floor" + gap + "VII" + gap;
            queue.update(List.of("Queued: The Catacombs", tier, "Tier: Floor VII"));
            assertTrue(queue.allows(F7), tier);
            assertTrue(queue.unchanged(generation));
            queue.update(List.of("Queued: The Catacombs", tier));
            assertTrue(queue.allows(F7), tier);
            queue.update(List.of("Queued:" + gap + "MM The Catacombs", tier));
            assertTrue(queue.allows(new DungeonFloor("M7")), tier);
            assertFalse(queue.allows(F7));
            queue.update(List.of("Queued: The Catacombs", "Tier: Floor" + gap + "Entrance"));
            assertTrue(queue.allows(new DungeonFloor("E")));
            for (String invalid : List.of("17", "1" + gap + "7", "M7", "VIII")) {
                queue.update(List.of("Queued: The Catacombs", "Tier: Floor VII"));
                queue.update(List.of("Queued: The Catacombs", "Tier:" + gap + invalid));
                assertFalse(queue.allows(F7), invalid);
                assertFalse(queue.allows(new DungeonFloor("M7")), invalid);
            }
        }
    }

    @Test
    void hiddenFormattingStillAllowsAFullTierButNeverAnInvalidSuffix() {
        for (String whitespace : List.of("\u200b", "\u2060", "\u202f", "\ufeff", "\u00a0")) {
            assertTrue(DungeonFloor.fromScoreboard(List.of("Queued: The Catacombs",
                    "Tier:" + whitespace + " Floor VII" + whitespace)).filter(F7::equals).isPresent());
            assertTrue(DungeonFloor.fromScoreboard(List.of("Queued: The Catacombs",
                    "Tier: Floor 1" + whitespace + "7")).isEmpty());
        }
    }
}
