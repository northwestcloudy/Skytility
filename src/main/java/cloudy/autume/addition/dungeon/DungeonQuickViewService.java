package cloudy.autume.addition.dungeon;

import cloudy.autume.addition.network.QcaApiClient;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.BooleanSupplier;

/** Coalesced Dungeon snapshot loads with one bounded connection retry. */
public final class DungeonQuickViewService {
    static final Duration SESSION_CACHE_TTL = Duration.ofSeconds(60);
    private static final Set<String> PLAYER_UNAVAILABLE_CODES = Set.of(
            "PLAYER_NOT_FOUND",
            "HYPIXEL_PLAYER_NOT_FOUND",
            "UPSTREAM_NOT_FOUND",
            "SKYBLOCK_PROFILES_NOT_FOUND",
            "SKYBLOCK_MEMBER_NOT_FOUND");

    private final Gateway gateway;
    private final BooleanSupplier retryAllowed;
    private final Clock clock;
    private final Map<String, Entry> cache = new HashMap<>();
    private final Map<String, CompletableFuture<DungeonQuickViewSnapshot>> inFlight = new HashMap<>();
    private long session;

    public DungeonQuickViewService(QcaApiClient apiClient, Clock clock) {
        this(Objects.requireNonNull(apiClient, "apiClient")::fetchDungeonQuickView, clock);
    }

    DungeonQuickViewService(Gateway gateway, Clock clock) {
        this(gateway, clock, () -> true);
    }

    DungeonQuickViewService(Gateway gateway, Clock clock, BooleanSupplier retryAllowed) {
        this.retryAllowed = Objects.requireNonNull(retryAllowed, "retryAllowed");
        this.gateway = Objects.requireNonNull(gateway, "gateway");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public synchronized CompletableFuture<DungeonQuickViewSnapshot> load(String playerName, String floor) {
        return load(playerName, floor, true);
    }

    /**
     * Loads evidence for an automatic admission decision without reusing the
     * successful Profile-display cache. A request already in flight may still
     * be coalesced because it represents the same current network acquisition.
     */
    synchronized CompletableFuture<DungeonQuickViewSnapshot> loadForAdmission(
            String playerName, String floor) {
        return load(playerName, floor, false);
    }

    private CompletableFuture<DungeonQuickViewSnapshot> load(
            String playerName, String floor, boolean allowSuccessfulCache) {
        String target = normalizedPlayer(playerName);
        String normalizedFloor = normalizedFloor(floor);
        String key = cacheKey(target, normalizedFloor);
        Instant now = clock.instant();
        if (allowSuccessfulCache) {
            Entry existingCache = cache.get(key);
            if (existingCache != null && now.isBefore(existingCache.validUntil)) {
                return CompletableFuture.completedFuture(existingCache.snapshot);
            }
            cache.remove(key);
        }
        CompletableFuture<DungeonQuickViewSnapshot> existing = inFlight.get(key);
        if (existing != null && !existing.isDone()) return existing;

        long requestSession = session;
        CompletableFuture<QcaApiClient.Response> network;
        try {
            network = fetch(target, normalizedFloor, requestSession);
        } catch (RuntimeException exception) {
            return CompletableFuture.failedFuture(mapFailure(exception));
        }
        CompletableFuture<DungeonQuickViewSnapshot> result = network.handle((response, failure) -> {
            if (failure != null) throw new CompletionException(mapFailure(failure));
            if (response.statusCode() != 200) throw responseFailure(response);
            return DungeonQuickViewSnapshot.parse(response.body());
        }).thenApply(snapshot -> {
            if (!snapshot.playerName().equalsIgnoreCase(target)) {
                throw new DungeonQuickViewException(
                        "The Dungeon quick-view response named a different player.");
            }
            if (!snapshot.queryName().isBlank()
                    && !snapshot.queryName().equalsIgnoreCase(target)) {
                throw new DungeonQuickViewException(
                        "The Dungeon quick-view response was for a different query.");
            }
            synchronized (DungeonQuickViewService.this) {
                // A reset can race a response that already finished parsing.
                if (session == requestSession) {
                    Instant received = clock.instant();
                    cache.values().removeIf(entry -> !received.isBefore(entry.validUntil));
                    cache.put(key, new Entry(snapshot, received.plus(SESSION_CACHE_TTL)));
                }
            }
            return snapshot;
        });
        inFlight.put(key, result);
        result.whenComplete((ignored, failure) -> {
            if (result.isCancelled()) network.cancel(true);
            synchronized (DungeonQuickViewService.this) {
                if (inFlight.get(key) == result) inFlight.remove(key);
            }
        });
        return result;
    }

    // A connection timeout occurs before the HTTP request is sent. Never replay a received
    // status, a slow response body, or an invalid profile. Both attempts share one in-flight load.
    private CompletableFuture<QcaApiClient.Response> fetch(String target, String floor, long requestSession) {
        var first = gateway.fetch(target, floor);
        var result = new CompletableFuture<QcaApiClient.Response>();
        result.whenComplete((ignored, failure) -> {
            if (result.isCancelled()) first.cancel(true);
        });
        first.whenComplete((response, failure) -> {
            if (failure == null) {
                result.complete(response);
                return;
            }
            if (!(rootCause(failure) instanceof HttpConnectTimeoutException)) {
                result.completeExceptionally(failure);
                return;
            }
            CompletableFuture<QcaApiClient.Response> retry;
            try {
                synchronized (this) {
                    if (requestSession != session || result.isDone() || !retryAllowed.getAsBoolean()) {
                        result.completeExceptionally(failure);
                        return;
                    }
                    retry = gateway.fetch(target, floor);
                }
            } catch (RuntimeException exception) {
                result.completeExceptionally(exception);
                return;
            }
            result.whenComplete((ignored, error) -> {
                if (result.isCancelled()) retry.cancel(true);
            });
            retry.whenComplete((next, error) -> {
                if (error != null) result.completeExceptionally(error);
                else result.complete(next);
            });
        });
        return result;
    }

    /** Returns fresh session data without starting network work. */
    synchronized DungeonQuickViewSnapshot cached(String playerName, String floor) {
        String key = cacheKey(normalizedPlayer(playerName), normalizedFloor(floor));
        Entry existing = cache.get(key);
        if (existing == null) return null;
        if (clock.instant().isBefore(existing.validUntil)) return existing.snapshot;
        cache.remove(key);
        return null;
    }

    public void reset() {
        List<CompletableFuture<DungeonQuickViewSnapshot>> pending;
        synchronized (this) {
            session++;
            cache.clear();
            if (inFlight.isEmpty()) return;
            pending = List.copyOf(inFlight.values());
            inFlight.clear();
        }
        // cancel() can synchronously remove an entry or start a new load.
        for (var future : pending) future.cancel(true);
    }

    private static DungeonQuickViewException responseFailure(QcaApiClient.Response response) {
        String message = "Dungeon profile data is temporarily unavailable.";
        String code = "";
        int retryAfter = retrySeconds(response.firstHeader("Retry-After"));
        try {
            JsonObject root = JsonParser.parseString(response.body()).getAsJsonObject();
            JsonObject error = root.getAsJsonObject("error");
            JsonElement retry = error == null ? null : error.get("retryAfterSeconds");
            if (retry != null && retry.isJsonPrimitive()) {
                retryAfter = Math.max(retryAfter, retrySeconds(retry.getAsString()));
            }
            JsonElement rawMessage = error == null ? null : error.get("message");
            if (rawMessage != null && rawMessage.isJsonPrimitive()
                    && rawMessage.getAsJsonPrimitive().isString()) message = rawMessage.getAsString();
            JsonElement rawCode = error == null ? null : error.get("code");
            if (rawCode != null && rawCode.isJsonPrimitive()
                    && rawCode.getAsJsonPrimitive().isString()) code = rawCode.getAsString();
        } catch (RuntimeException ignored) { }
        DungeonQuickViewException.Scope scope = response.statusCode() == 404
                && PLAYER_UNAVAILABLE_CODES.contains(code)
                ? DungeonQuickViewException.Scope.PLAYER
                : DungeonQuickViewException.Scope.SERVICE;
        if (response.statusCode() == 429 && retryAfter == 0) retryAfter = 30;
        return new DungeonQuickViewException(message, null, scope, retryAfter);
    }

    private static int retrySeconds(String value) {
        if (value == null || value.isBlank()) return 0;
        try {
            return Math.clamp(Long.parseLong(value.trim()), 0, 3600);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static Throwable rootCause(Throwable failure) {
        Throwable cause = failure;
        while (cause instanceof CompletionException && cause.getCause() != null) cause = cause.getCause();
        return cause;
    }

    private static DungeonQuickViewException mapFailure(Throwable failure) {
        Throwable cause = rootCause(failure);
        if (cause instanceof DungeonQuickViewException exception) return exception;
        if (cause instanceof QcaApiClient.ResponseTooLargeException) {
            return new DungeonQuickViewException("Dungeon profile response was too large.", cause);
        }
        if (cause instanceof CancellationException) {
            return new DungeonQuickViewException("Dungeon profile request was cancelled.", cause);
        }
        if (cause instanceof HttpConnectTimeoutException) {
            return new DungeonQuickViewException("Dungeon profile connection timed out.", cause);
        }
        if (cause instanceof HttpTimeoutException) {
            return new DungeonQuickViewException("Dungeon profile response timed out.", cause);
        }
        if (cause instanceof IOException) {
            return new DungeonQuickViewException("Dungeon profile service is temporarily unavailable.", cause);
        }
        return new DungeonQuickViewException("Dungeon profile request failed.", cause);
    }

    private static String normalizedPlayer(String value) {
        String player = value == null ? "" : value.trim();
        if (!player.matches("[A-Za-z0-9_]{3,16}")) throw new IllegalArgumentException("Invalid player name");
        return player;
    }

    private static String normalizedFloor(String value) {
        String floor = value == null ? "" : value.trim().toUpperCase(java.util.Locale.ROOT);
        if (!floor.isEmpty() && !floor.matches("(?:E|[FM][1-7])")) {
            throw new IllegalArgumentException("Invalid Dungeon floor");
        }
        return floor;
    }

    private static String cacheKey(String playerName, String floor) {
        return playerName.toLowerCase(java.util.Locale.ROOT) + '|' + floor;
    }

    private record Entry(DungeonQuickViewSnapshot snapshot, Instant validUntil) { }

    @FunctionalInterface
    interface Gateway {
        CompletableFuture<QcaApiClient.Response> fetch(String target, String floor);
    }
}
