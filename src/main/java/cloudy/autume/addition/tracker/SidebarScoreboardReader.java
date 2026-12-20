package cloudy.autume.addition.tracker;

import cloudy.autume.addition.compat.MinecraftClientCompat;
import cloudy.autume.addition.weather.IslandWeatherParser;
import net.minecraft.ChatFormatting;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Reads the sidebar's visible name components, including custom-font Unicode glyphs. */
final class SidebarScoreboardReader {
    private static final int MAX_VISIBLE_ENTRIES = 15;
    private static final Comparator<PlayerScoreEntry> DISPLAY_ORDER =
            Comparator.comparingInt(PlayerScoreEntry::value).reversed()
                    .thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER);

    private SidebarScoreboardReader() {
    }

    private enum Projection { VISIBLE, QUEST, TERMINAL, WEATHER }

    static List<String> read(Scoreboard scoreboard, String localScoreboardName) {
        return read(scoreboard, localScoreboardName, Projection.VISIBLE);
    }

    static List<String> questRows(Scoreboard scoreboard, String localScoreboardName) {
        return read(scoreboard, localScoreboardName, Projection.QUEST);
    }

    static List<String> terminalRows(Scoreboard scoreboard, String localScoreboardName) {
        return read(scoreboard, localScoreboardName, Projection.TERMINAL);
    }

    static List<String> weatherRows(Scoreboard scoreboard, String localScoreboardName) {
        return read(scoreboard, localScoreboardName, Projection.WEATHER);
    }

    private static List<String> read(Scoreboard scoreboard, String localScoreboardName, Projection projection) {
        Objective objective = displayedObjective(scoreboard, localScoreboardName);
        if (objective == null) return List.of();

        List<String> lines = new ArrayList<>();
        if (projection == Projection.VISIBLE || projection == Projection.QUEST) {
            lines.add(plain(objective.getDisplayName().getString()));
        }
        scoreboard.listPlayerScores(objective).stream()
                .filter(entry -> !entry.isHidden())
                .sorted(DISPLAY_ORDER)
                .limit(MAX_VISIBLE_ENTRIES)
                .forEach(entry -> appendRow(lines, scoreboard.getPlayersTeam(entry.owner()), entry, projection));
        return List.copyOf(lines);
    }

    private static void appendRow(List<String> lines, PlayerTeam team, PlayerScoreEntry entry, Projection projection) {
        String visible = plain(PlayerTeam.formatNameForTeam(team, entry.ownerName()).getString());
        if (team != null && entry.display() == null) {
            String joined = plain(team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString());
            if (!joined.isEmpty() && !joined.equals(visible)) {
                switch (projection) {
                    case QUEST -> visible = joined;
                    case TERMINAL -> lines.add(joined); // Both readings can reveal conflicting floors.
                    case WEATHER, VISIBLE -> {
                        // Never discard a real custom-font holder, even an unknown or conflicting icon.
                        boolean hasIcon = entry.owner().codePoints()
                                .anyMatch(cp -> Character.getType(cp) == Character.PRIVATE_USE);
                        if (!hasIcon && (LocationTracker.isSplitLocation(visible, joined)
                                || projection == Projection.WEATHER
                                && IslandWeatherParser.isSplitWeatherRow(joined, plain(entry.owner())))) {
                            visible = joined;
                        }
                    }
                }
            }
        }
        if (!visible.isEmpty()) lines.add(visible);
    }

    private static Objective displayedObjective(Scoreboard scoreboard, String localScoreboardName) {
        if (scoreboard == null) return null;
        PlayerTeam team = localScoreboardName == null ? null
                : scoreboard.getPlayersTeam(localScoreboardName);
        DisplaySlot slot = team == null ? null : MinecraftClientCompat.teamSidebarSlot(team);
        if (slot != null) {
            Objective colored = scoreboard.getDisplayObjective(slot);
            if (colored != null) return colored;
        }
        return scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
    }

    private static String plain(String text) {
        String stripped = ChatFormatting.stripFormatting(text);
        return stripped == null ? "" : stripped.trim();
    }
}
