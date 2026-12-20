package cloudy.autume.addition.tracker;

import cloudy.autume.addition.compat.MinecraftClientCompat;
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

    private enum Projection { VISIBLE, QUEST, TERMINAL }

    static List<String> read(Scoreboard scoreboard, String localScoreboardName) {
        return read(scoreboard, localScoreboardName, Projection.VISIBLE);
    }

    static List<String> questRows(Scoreboard scoreboard, String localScoreboardName) {
        return read(scoreboard, localScoreboardName, Projection.QUEST);
    }

    static List<String> terminalRows(Scoreboard scoreboard, String localScoreboardName) {
        return read(scoreboard, localScoreboardName, Projection.TERMINAL);
    }

    private static List<String> read(Scoreboard scoreboard, String localScoreboardName, Projection projection) {
        Objective objective = displayedObjective(scoreboard, localScoreboardName);
        if (objective == null) return List.of();

        List<String> lines = new ArrayList<>();
        if (projection != Projection.TERMINAL) lines.add(plain(objective.getDisplayName().getString()));
        scoreboard.listPlayerScores(objective).stream()
                .filter(entry -> !entry.isHidden())
                .sorted(DISPLAY_ORDER)
                .limit(MAX_VISIBLE_ENTRIES)
                .forEach(entry -> appendRow(lines, scoreboard.getPlayersTeam(entry.owner()), entry, projection));
        return List.copyOf(lines);
    }

    private static void appendRow(List<String> lines, PlayerTeam team, PlayerScoreEntry entry, Projection projection) {
        // A Hypixel score holder can be a separator inside a word or carry real text.
        // Check both readings for floors, without stripping an explicit display or a weather glyph.
        String joined = "";
        if (projection != Projection.VISIBLE && team != null && entry.display() == null) {
            joined = plain(team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString());
            if (!joined.isEmpty()) {
                lines.add(joined);
                if (projection == Projection.QUEST) return;
            }
        }
        String visible = plain(PlayerTeam.formatNameForTeam(team, entry.ownerName()).getString());
        if (!visible.isEmpty() && !visible.equals(joined)) lines.add(visible);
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
