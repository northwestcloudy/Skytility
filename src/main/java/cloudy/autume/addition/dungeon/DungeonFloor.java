package cloudy.autume.addition.dungeon;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** The floor advertised by the local player's active Dungeon Finder queue. */
public record DungeonFloor(String id) {
    private static final Pattern ACTIVE_FLOOR = Pattern.compile(
            "(?i)^(?:[\\uE067⏣\\uE020ф]\\h*)?The\\h+Catacombs\\h*\\((?:E|[FM][1-7])\\)$");
    private static final Pattern FLOOR_ID = Pattern.compile("E|[FM][1-7]");
    private static final Pattern SEPARATORS = Pattern.compile("[\\u200b-\\u200d\\u2060\\ufeff]");
    // Collapse unusual or repeated horizontal spacing while keeping digits separated.
    private static final Pattern EXTRA_SPACE = Pattern.compile("(?: \\h|[\\h&&[^ ]])\\h*");
    private static final Pattern TIER = Pattern.compile("(?:FLOOR\\h*|([FM]))?([IVX]+|[1-7])");

    public DungeonFloor {
        id = id == null ? "" : id.toUpperCase(Locale.ROOT);
        if (!FLOOR_ID.matcher(id).matches()) throw new IllegalArgumentException("Invalid Dungeon floor");
    }

    public static Optional<DungeonFloor> fromScoreboard(Iterable<String> lines) {
        return observe(lines).floor();
    }

    /**
     * Keeps a valid floor across a transient partial scoreboard update, but
     * clears it as soon as the Catacombs queue itself disappears or changes
     * between normal and Master Mode.
     */
    static Optional<DungeonFloor> retainWhileQueued(DungeonFloor previous, Iterable<String> lines) {
        return retainedFloor(previous, observe(lines));
    }

    static Optional<DungeonFloor> retainedFloor(DungeonFloor previous, Observation observation) {
        if (observation.conflicting() || observation.activeDungeon()) return Optional.empty();
        if (!observation.queued()) return Optional.empty();
        if (observation.floor().isPresent()) return observation.floor();
        if (previous == null || previous.id().startsWith("M") != observation.master()) {
            return Optional.empty();
        }
        return Optional.of(previous);
    }

    static Observation observe(Iterable<String> lines) {
        boolean queued = false;
        boolean master = false;
        boolean activeDungeon = false;
        boolean meaningful = false;
        boolean conflicting = false;
        String tier = null;
        if (lines == null) {
            return new Observation(false, false, false, false, false, Optional.empty());
        }
        for (String raw : lines) {
            String line = clean(raw);
            if (!line.isEmpty()) meaningful = true;
            String lower = line.toLowerCase(Locale.ROOT);
            if (lower.startsWith("queued:") && lower.contains("catacombs")) {
                boolean mode = lower.contains("master") || lower.contains(" mm");
                if (queued && master != mode) conflicting = true;
                queued = true;
                master = mode;
            }
            if (ACTIVE_FLOOR.matcher(line).matches()
                    || lower.startsWith("cleared:")
                    || lower.startsWith("dungeon cleared:")) {
                activeDungeon = true;
            }
            if (lower.startsWith("tier:")) {
                String next = line.substring(line.indexOf(':') + 1).trim();
                if (tier != null && !tier.equalsIgnoreCase(next)) conflicting = true;
                tier = next;
            }
        }
        if (!queued || tier == null || activeDungeon || conflicting) {
            return new Observation(queued, master, activeDungeon, meaningful, conflicting, Optional.empty());
        }
        String normalized = tier.toUpperCase(Locale.ROOT);
        if (!master && (normalized.equals("ENTRANCE") || normalized.equals("FLOOR ENTRANCE"))) {
            return new Observation(true, false, false, meaningful, false,
                    Optional.of(new DungeonFloor("E")));
        }
        var number = TIER.matcher(normalized);
        String mode = master ? "M" : "F";
        if (!number.matches() || number.group(1) != null && !number.group(1).equals(mode)) {
            return new Observation(true, master, false, meaningful, true, Optional.empty());
        }
        int value = roman(number.group(2));
        if (value < 1 || value > 7) {
            return new Observation(true, master, false, meaningful, true, Optional.empty());
        }
        return new Observation(true, master, false, meaningful, false,
                Optional.of(new DungeonFloor(mode + value)));
    }

    private static int roman(String value) {
        return switch (value) {
            case "I", "1" -> 1;
            case "II", "2" -> 2;
            case "III", "3" -> 3;
            case "IV", "4" -> 4;
            case "V", "5" -> 5;
            case "VI", "6" -> 6;
            case "VII", "7" -> 7;
            default -> -1;
        };
    }

    private static String clean(String raw) {
        String stripped = net.minecraft.ChatFormatting.stripFormatting(raw == null ? "" : raw);
        if (stripped == null) return "";
        String visible = SEPARATORS.matcher(stripped).replaceAll("");
        return EXTRA_SPACE.matcher(visible).replaceAll(" ").trim();
    }

    record Observation(boolean queued, boolean master, boolean activeDungeon,
                       boolean meaningful, boolean conflicting, Optional<DungeonFloor> floor) { }
}
