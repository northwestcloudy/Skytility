package cloudy.autume.addition.tracker;

import cloudy.autume.addition.weather.IslandWeatherParser;
import cloudy.autume.addition.weather.WeatherSnapshot;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ScoreAccess;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

final class SidebarScoreboardReaderTest {
    @Test
    void retainsTheOwnerGlyphBetweenTeamPrefixAndSuffix() {
        Scoreboard scoreboard = new Scoreboard();
        Objective objective = objective(scoreboard, "sidebar", "§eSKYBLOCK");
        scoreboard.setDisplayObjective(DisplaySlot.SIDEBAR, objective);
        String glyph = "\uE094";
        score(scoreboard, objective, glyph, 1);
        PlayerTeam team = scoreboard.addPlayerTeam("weather");
        team.setPlayerPrefix(Component.literal("§7 12:34 §f"));
        team.setPlayerSuffix(Component.literal(" §8"));
        scoreboard.addPlayerToTeam(glyph, team);

        assertEquals(List.of("SKYBLOCK", "12:34 " + glyph),
                SidebarScoreboardReader.read(scoreboard, "local"));
    }

    @Test
    void recoversAllWeatherClocksSplitAroundScoreHoldersWithoutChangingTheOtherReaders() {
        String clock = "7:30pm \uE094";
        for (String key : List.of("⚽", "🍫", "internal0")) {
            for (int split = 0; split <= clock.length(); split++) {
                Scoreboard board = new Scoreboard();
                Objective sidebar = objective(board, "sidebar", "SKYBLOCK");
                board.setDisplayObjective(DisplaySlot.SIDEBAR, sidebar);
                String prefix = clock.substring(0, split);
                String suffix = clock.substring(split);
                teamScore(board, sidebar, key, 1, prefix, suffix);
                assertEquals(List.of(clock), SidebarScoreboardReader.weatherRows(board, "local"));
                assertEquals(List.of("SKYBLOCK", prefix + key + suffix), SidebarScoreboardReader.read(board, "local"));
                assertEquals(List.of("SKYBLOCK", clock), SidebarScoreboardReader.questRows(board, "local"));
            }
        }
    }

    @Test
    void preservesRealIconsAndExplicitDisplaysAndRejectsUnknownOrConflictingHolders() {
        Scoreboard board = new Scoreboard();
        Objective sidebar = objective(board, "sidebar", "\uE094");
        board.setDisplayObjective(DisplaySlot.SIDEBAR, sidebar);
        teamScore(board, sidebar, "\uE094", 4, "7:30pm ", "");
        teamScore(board, sidebar, "id", 3, "7:30pm ", "").display(Component.literal("\uE094"));
        teamScore(board, sidebar, "id2", 2, "7:30pm ", "\uE094").display(Component.literal("Guild"));
        teamScore(board, sidebar, "⚽", 1, "§b\uE094", "§r");
        assertEquals(List.of("7:30pm \uE094", "7:30pm \uE094", "7:30pm Guild\uE094", "\uE094"),
                SidebarScoreboardReader.weatherRows(board, "local"));

        for (String key : List.of("\uE091", "\uE7FF")) {
            Scoreboard other = new Scoreboard();
            Objective obj = objective(other, "other", "\uE094");
            other.setDisplayObjective(DisplaySlot.SIDEBAR, obj);
            teamScore(other, obj, key, 1, "7:30pm ", "\uE094");
            var rows = SidebarScoreboardReader.weatherRows(other, "local");
            assertEquals(List.of("7:30pm " + key + "\uE094"), rows);
            assertFalse(IslandWeatherParser.parse(IslandArea.DWARVEN_MINES,
                    WeatherSnapshot.EvidenceSource.SCOREBOARD, rows).recognized());
        }
    }

    @Test
    void pairsAReconstructedClockWithTheSameVisibleSidebarLocation() {
        Scoreboard board = new Scoreboard();
        Objective sidebar = objective(board, "sidebar", "SKYBLOCK");
        board.setDisplayObjective(DisplaySlot.SIDEBAR, sidebar);
        teamScore(board, sidebar, "internal0", 3, "7:30p", "m \uE094");
        teamScore(board, sidebar, "internal1", 2, "\uE067 Dwarven Mi", "nes");
        score(board, sidebar, "Travel to Crystal Hollows", 1);
        var rows = SidebarScoreboardReader.weatherRows(board, "local");
        assertEquals("\uE067 Dwarven Mines", SidebarScoreboardReader.read(board, "local").get(2));
        HypixelSessionTracker.markLocation("test", "SKYBLOCK", "", "", "");
        try {
            IslandArea area = LocationTracker.weatherIsland(rows);
            assertEquals(IslandArea.DWARVEN_MINES, area);
            assertEquals("dwarven_mines.breeze", IslandWeatherParser.parse(area,
                    WeatherSnapshot.EvidenceSource.SCOREBOARD, rows).snapshot().weather().id());
            assertEquals(IslandArea.NONE, LocationTracker.weatherIsland(List.of("Travel to Crystal Hollows")));
        } finally {
            HypixelSessionTracker.reset();
        }
    }

    @Test
    void questRowsJoinSplitTeamTextWithoutChangingWeatherOrExplicitDisplays() {
        Scoreboard board = new Scoreboard();
        Objective objective = objective(board, "sidebar", "SKYBLOCK");
        board.setDisplayObjective(DisplaySlot.SIDEBAR, objective);
        List<String> rows = List.of("Slayer Quest", "Sven Packmaster V", "11/45 Kills");
        for (int i = 0; i < rows.size(); i++) {
            String key = "internal" + i;
            score(board, objective, key, 5 - i);
            PlayerTeam team = board.addPlayerTeam("team" + i);
            team.setPlayerPrefix(Component.literal(rows.get(i).substring(0, 6)));
            team.setPlayerSuffix(Component.literal(rows.get(i).substring(6)));
            board.addPlayerToTeam(key, team);
        }
        score(board, objective, "icon", 2).display(Component.literal("☽"));
        PlayerTeam time = board.addPlayerTeam("time");
        time.setPlayerPrefix(Component.literal("7:50pm "));
        board.addPlayerToTeam("icon", time);
        score(board, objective, "www.hypixel.net", 1);
        assertEquals(List.of("SKYBLOCK", "Slayer Quest", "Sven Packmaster V", "11/45 Kills",
                "7:50pm ☽", "www.hypixel.net"), SidebarScoreboardReader.questRows(board, "local"));
        assertEquals("Slayerinternal0 Quest", SidebarScoreboardReader.read(board, "local").get(1));
    }

    @Test
    void terminalRowsRecoverFloorsSplitAroundSyntheticHoldersAndKeepConflictingEvidence() {
        Scoreboard board = new Scoreboard();
        Objective sidebar = objective(board, "sidebar", "SKYBLOCK");
        board.setDisplayObjective(DisplaySlot.SIDEBAR, sidebar);
        teamScore(board, sidebar, "internal0", 3, "§7⏣ The Catacombs (F", "7)");
        teamScore(board, sidebar, "⚽", 2, "\uE067 The Cata", "combs (M7)");
        score(board, sidebar, "The Catacombs (F6)", 1);

        assertEquals(List.of("⏣ The Catacombs (F7)", "⏣ The Catacombs (Finternal07)",
                "\uE067 The Catacombs (M7)", "\uE067 The Cata⚽combs (M7)", "The Catacombs (F6)"),
                SidebarScoreboardReader.terminalRows(board, "local"));
        assertEquals("⏣ The Catacombs (Finternal07)", SidebarScoreboardReader.read(board, "local").get(1));
    }

    @Test
    void terminalRowsPreserveARealOwnerAndNeverStripAnExplicitDisplayToManufactureAFloor() {
        Scoreboard board = new Scoreboard();
        Objective sidebar = objective(board, "sidebar", "The Catacombs (F7)");
        board.setDisplayObjective(DisplaySlot.SIDEBAR, sidebar);
        teamScore(board, sidebar, "M7", 3, "⏣ The Catacombs (", ")");
        teamScore(board, sidebar, "id", 2, "The Cata", "combs (F7)").display(Component.literal("other"));
        score(board, sidebar, "alt", 1).display(Component.literal("The Catacombs (M7)"));

        assertEquals(List.of("⏣ The Catacombs ()", "⏣ The Catacombs (M7)", "The Cataothercombs (F7)",
                "The Catacombs (M7)"), SidebarScoreboardReader.terminalRows(board, "local"));
    }

    @Test
    void terminalRowsApplyTheVisibleEntryLimitBeforeReconstructingSplitText() {
        Scoreboard board = new Scoreboard();
        Objective sidebar = objective(board, "sidebar", "SKYBLOCK");
        board.setDisplayObjective(DisplaySlot.SIDEBAR, sidebar);
        teamScore(board, sidebar, "#hidden", 100, "The Catacombs (F", "7)");
        IntStream.range(0, 14).forEach(i -> score(board, sidebar, "line" + i, 30 - i));
        teamScore(board, sidebar, "last", 2, "The Catacombs (M7)", "");
        teamScore(board, sidebar, "outside", 1, "The Catacombs (F", "6)");

        assertEquals(List.of("The Catacombs (M7)", "The Catacombs (M7)last"),
                SidebarScoreboardReader.terminalRows(board, "local").stream().skip(14).toList());
    }

    @Test
    void usesModernDisplayNameWithoutLeakingItsHiddenOwnerIdentifier() {
        Scoreboard scoreboard = new Scoreboard();
        Objective objective = objective(scoreboard, "sidebar", "SKYBLOCK");
        scoreboard.setDisplayObjective(DisplaySlot.SIDEBAR, objective);
        score(scoreboard, objective, "internalId", 1)
                .display(Component.literal("§f\uE094"));
        PlayerTeam team = scoreboard.addPlayerTeam("decorations");
        team.setPlayerPrefix(Component.literal("12:34 "));
        team.setPlayerSuffix(Component.literal(" "));
        scoreboard.addPlayerToTeam("internalId", team);

        assertEquals(List.of("SKYBLOCK", "12:34 \uE094"),
                SidebarScoreboardReader.read(scoreboard, "local"));
    }

    @Test
    void readsTeamlessNamesInVanillaScoreAndCaseInsensitiveTieOrder() {
        Scoreboard scoreboard = new Scoreboard();
        Objective objective = objective(scoreboard, "sidebar", "SKYBLOCK");
        scoreboard.setDisplayObjective(DisplaySlot.SIDEBAR, objective);
        score(scoreboard, objective, "bottom", 1);
        score(scoreboard, objective, "Beta", 2);
        score(scoreboard, objective, "alpha", 2);
        score(scoreboard, objective, "Profile: Apple", 3);

        assertEquals(List.of("SKYBLOCK", "Profile: Apple", "alpha", "Beta", "bottom"),
                SidebarScoreboardReader.read(scoreboard, "local"));
    }

    @Test
    void excludesHiddenScoresAndRowsBeyondTheFifteenVisibleEntries() {
        Scoreboard scoreboard = new Scoreboard();
        Objective objective = objective(scoreboard, "sidebar", "SKYBLOCK");
        scoreboard.setDisplayObjective(DisplaySlot.SIDEBAR, objective);
        score(scoreboard, objective, "#hidden", 100);
        IntStream.range(0, 16).forEach(index ->
                score(scoreboard, objective, "line" + index, 16 - index));

        List<String> expected = new ArrayList<>(List.of("SKYBLOCK"));
        IntStream.range(0, 15).mapToObj(index -> "line" + index).forEach(expected::add);
        assertEquals(expected, SidebarScoreboardReader.read(scoreboard, "local"));
    }

    @Test
    void prefersTheLocalTeamsColoredSidebarAndFallsBackWhenItIsAbsent() {
        Scoreboard scoreboard = new Scoreboard();
        Objective shared = objective(scoreboard, "shared", "Shared");
        scoreboard.setDisplayObjective(DisplaySlot.SIDEBAR, shared);
        PlayerTeam local = scoreboard.addPlayerTeam("localTeam");
        SidebarTeamTestFixture.setRed(local);
        scoreboard.addPlayerToTeam("local", local);
        assertEquals(List.of("Shared"), SidebarScoreboardReader.read(scoreboard, "local"));

        Objective colored = objective(scoreboard, "colored", "Actual Sidebar");
        scoreboard.setDisplayObjective(DisplaySlot.TEAM_RED, colored);
        score(scoreboard, colored, "\uE094", 1);
        score(scoreboard, shared, "not visible", 1);
        assertEquals(List.of("Actual Sidebar", "\uE094"),
                SidebarScoreboardReader.read(scoreboard, "local"));
    }

    @Test
    void returnsNoEvidenceWithoutADisplayedSidebar() {
        Scoreboard scoreboard = new Scoreboard();
        Objective unused = objective(scoreboard, "unused", "Unused");
        score(scoreboard, unused, "\uE094", 1);
        assertEquals(List.of(), SidebarScoreboardReader.read(scoreboard, "local"));
    }

    private static Objective objective(Scoreboard scoreboard, String name, String title) {
        return scoreboard.addObjective(name, ObjectiveCriteria.DUMMY, Component.literal(title),
                ObjectiveCriteria.RenderType.INTEGER, false, null);
    }

    private static ScoreAccess teamScore(Scoreboard board, Objective sidebar, String owner,
                                         int value, String prefix, String suffix) {
        PlayerTeam team = board.addPlayerTeam("team" + value);
        team.setPlayerPrefix(Component.literal(prefix));
        team.setPlayerSuffix(Component.literal(suffix));
        board.addPlayerToTeam(owner, team);
        return score(board, sidebar, owner, value);
    }

    private static ScoreAccess score(Scoreboard scoreboard, Objective objective, String owner, int value) {
        ScoreAccess score = scoreboard.getOrCreatePlayerScore(ScoreHolder.forNameOnly(owner), objective);
        score.set(value);
        return score;
    }
}
