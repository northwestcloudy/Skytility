package cloudy.autume.addition.weather;

import cloudy.autume.addition.tracker.IslandArea;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class IslandWeatherCatalogTest {
    @AfterEach
    void resetTracker() {
        IslandWeatherTracker.reset();
    }

    @Test
    void pinsTheCompleteOfficial0272IslandTableAndExcludesMineshafts() {
        IslandWeatherCatalog catalog = IslandWeatherCatalog.instance();
        assertEquals(1, catalog.schemaVersion());
        assertEquals("hypixel-skyblock-0.27.2", catalog.contentVersion());
        assertEquals(11, catalog.islands().size());
        assertEquals(22, catalog.islands().stream().flatMap(entry -> entry.weather().stream()).count());
        assertFalse(IslandArea.MINESHAFT.isWeatherIsland());
        assertTrue(catalog.island(IslandArea.MINESHAFT).isEmpty());
    }

    @Test
    void parsesOnlyExplicitCurrentIslandEvidenceAndAnExplicitTimer() {
        var parsed = IslandWeatherParser.parse(IslandArea.DWARVEN_MINES,
                WeatherSnapshot.EvidenceSource.TAB,
                List.of("Island Weather: Breeze - Ends in 12:34"));

        assertTrue(parsed.active());
        assertEquals("dwarven_mines.breeze", parsed.snapshot().weather().id());
        assertEquals(754L, parsed.snapshot().explicitRemainingSeconds());
        assertEquals(WeatherSnapshot.EvidenceSource.TAB, parsed.snapshot().evidenceSource());
    }

    @Test
    void rejectsCrossIslandNamesAndNeverInfersTheDocumentedCadence() {
        var crossIsland = IslandWeatherParser.parse(IslandArea.DWARVEN_MINES,
                WeatherSnapshot.EvidenceSource.SCOREBOARD, List.of("Weather: Ashfall"));
        var noEvidence = IslandWeatherParser.parse(IslandArea.DWARVEN_MINES,
                WeatherSnapshot.EvidenceSource.SCOREBOARD, List.of("Next weather in 20 minutes"));
        var mineshaft = IslandWeatherParser.parse(IslandArea.MINESHAFT,
                WeatherSnapshot.EvidenceSource.CHAT, List.of("Weather: Breeze"));

        assertFalse(crossIsland.recognized());
        assertFalse(noEvidence.recognized());
        assertFalse(mineshaft.recognized());
    }

    @Test
    void explicitClearAndIslandChangesInvalidateTheSnapshotImmediately() {
        assertTrue(IslandWeatherTracker.observe(IslandArea.THE_END,
                WeatherSnapshot.EvidenceSource.CHAT, List.of("Weather is Wispful.")));
        assertTrue(IslandWeatherTracker.current().isPresent());

        IslandWeatherTracker.onIslandChanged(IslandArea.CRIMSON_ISLE);
        assertTrue(IslandWeatherTracker.current().isEmpty());
        assertTrue(IslandWeatherTracker.observe(IslandArea.CRIMSON_ISLE,
                WeatherSnapshot.EvidenceSource.ACTION_BAR, List.of("Weather: Ashfall")));
        assertTrue(IslandWeatherTracker.observe(IslandArea.CRIMSON_ISLE,
                WeatherSnapshot.EvidenceSource.ACTION_BAR, List.of("Weather: Clear")));
        assertTrue(IslandWeatherTracker.current().isEmpty());
    }

    @Test
    void preservesAllUnitsInCompactAndSpacedTimers() {
        for (String timer : List.of("1h20m35s", "1h 20m 35s", "1:20:35", "1 hour 20 minutes 35 seconds")) {
            var result = IslandWeatherParser.parse(IslandArea.DWARVEN_MINES, WeatherSnapshot.EvidenceSource.TAB,
                    List.of("Weather: Breeze - Ends in " + timer));
            assertEquals(4835, result.snapshot().explicitRemainingSeconds(), timer);
        }
    }

    @Test
    void overflowingOrRepeatedWeatherTimersDoNotCrashOrInventTime() {
        for (String timer : List.of("1h ".repeat(4500), "1m2m", "9223372036854775807d",
                "9223372036854775807s 1m", "12:60", "1:02:60")) {
            var result = IslandWeatherParser.parse(IslandArea.DWARVEN_MINES, WeatherSnapshot.EvidenceSource.TAB,
                    List.of("Weather: Breeze - Ends in " + timer));
            assertTrue(result.active());
            assertFalse(result.snapshot().hasExplicitRemainingTime());
        }
    }

    @Test
    void multilineLabelsAndUnlabelledAnnouncementsAreStillRecognized() {
        for (String separator : List.of("\n","\r\n","\r","\u2028","\u0085")) {
            var result = IslandWeatherParser.parse(IslandArea.DWARVEN_MINES, WeatherSnapshot.EvidenceSource.TAB,
                    List.of("Info" + separator + "Weather:" + separator + "Breeze" + separator + "Remaining: 1m"));
            assertTrue(result.active());
            assertEquals(60, result.snapshot().explicitRemainingSeconds());
        }
        for (String text : List.of("Breeze HAS BEGUN!", "Breeze is now active.")) {
            assertTrue(IslandWeatherParser.parse(IslandArea.DWARVEN_MINES,
                    WeatherSnapshot.EvidenceSource.CHAT, List.of(text)).active());
        }
    }
}
