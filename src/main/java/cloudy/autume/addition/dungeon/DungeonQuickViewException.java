package cloudy.autume.addition.dungeon;

/** Safe failure from the dedicated Dungeon quick-view endpoint. */
public final class DungeonQuickViewException extends RuntimeException {
    enum Scope {
        PLAYER,
        REQUEST,
        SERVICE
    }

    private final Scope scope;
    private final int retryAfterSeconds;

    public DungeonQuickViewException(String message) {
        this(message, null, Scope.REQUEST);
    }

    public DungeonQuickViewException(String message, Throwable cause) {
        this(message, cause, Scope.REQUEST);
    }

    DungeonQuickViewException(String message, Throwable cause, Scope scope) {
        this(message, cause, scope, 0);
    }

    DungeonQuickViewException(String message, Throwable cause, Scope scope, int retryAfterSeconds) {
        super(safe(message), cause);
        this.retryAfterSeconds = Math.clamp(retryAfterSeconds, 0, 3600);
        this.scope = scope == null ? Scope.SERVICE : scope;
    }

    int retryAfterSeconds() {
        return retryAfterSeconds;
    }

    boolean isServiceFailure() {
        return scope == Scope.SERVICE;
    }

    private static String safe(String value) {
        if (value == null || value.isBlank()) return "Dungeon profile data is unavailable.";
        String normalized = value.replaceAll("[\\r\\n\\t]+", " ").trim();
        return normalized.length() <= 192 ? normalized : normalized.substring(0, 192);
    }
}
