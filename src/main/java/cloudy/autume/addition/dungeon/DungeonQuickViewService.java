package cloudy.autume.addition.dungeon;

import cloudy.autume.addition.network.QcaApiClient;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.http.HttpClient.Version;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpResponse;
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
import java.util.function.Consumer;

/** Coalesced Dungeon snapshot loads with one bounded connection retry. */
public final class DungeonQuickViewService {
    static final Duration SESSION_CACHE_TTL = Duration.ofSeconds(60);
    static final Duration FALLBACK_TTL = Duration.ofSeconds(60);
    private static final Set<String> PLAYER_UNAVAILABLE_CODES = Set.of(
            "PLAYER_NOT_FOUND",
            "HYPIXEL_PLAYER_NOT_FOUND",
            "UPSTREAM_NOT_FOUND",
            "SKYBLOCK_PROFILES_NOT_FOUND",
            "SKYBLOCK_MEMBER_NOT_FOUND");

    private final Gateway gateway;
    private final BooleanSupplier retryAllowed;
    private final Consumer<String> diagnostics;
    private final Clock clock;
    private final Map<String, Entry> cache = new HashMap<>();
    private final Map<String, CompletableFuture<DungeonQuickViewSnapshot>> inFlight = new HashMap<>();
    private long session;
    private Instant preferFallbackUntil = Instant.MIN;

    public DungeonQuickViewService(QcaApiClient apiClient, Clock clock) {
        this(Objects.requireNonNull(apiClient, "apiClient")::fetchDungeonQuickView, clock);
    }

    DungeonQuickViewService(Gateway gateway, Clock clock) {
        this(gateway, clock, () -> true);
    }

    DungeonQuickViewService(Gateway gateway, Clock clock, BooleanSupplier retryAllowed) {
        this(gateway, clock, retryAllowed, ignored -> { });
    }

    DungeonQuickViewService(Gateway gateway, Clock clock, BooleanSupplier retryAllowed,
                            Consumer<String> diagnostics) {
        this.retryAllowed = Objects.requireNonNull(retryAllowed, "retryAllowed");
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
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
        CompletableFuture<Reply> network;
        try {
            Version preferred = now.isBefore(preferFallbackUntil) ? Version.HTTP_1_1 : Version.HTTP_2;
            network = fetch(target, normalizedFloor, requestSession, preferred);
        } catch (RuntimeException exception) {
            return CompletableFuture.failedFuture(mapFailure(exception));
        }
        CompletableFuture<DungeonQuickViewSnapshot> result = network.handle((reply, failure) -> {
            if (failure != null) throw new CompletionException(mapFailure(failure));
            var response = reply.response;
            if (response.statusCode() != 200) throw responseFailure(response);
            var snapshot = DungeonQuickViewSnapshot.parse(response.body());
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
                    // Only a validated retry changes preference. Ordinary successes do not
                    // prolong it; a later real lookup probes the primary after expiry.
                    if (reply.retryVia != null) {
                        preferFallbackUntil = reply.retryVia == Version.HTTP_1_1
                                ? received.plus(FALLBACK_TTL) : Instant.MIN;
                    }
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

    // Both attempts share one in-flight load. The second pool is always the opposite
    // of the first, even if a concurrent lookup has changed the current preference.
    private CompletableFuture<Reply> fetch(String target, String floor, long requestSession, Version preferred) {
        var firstAttempt = new DungeonQuickViewAttempt(System::nanoTime);
        var first = gateway.fetch(target, floor, preferred, firstAttempt::receivedHeaders);
        var result = new CompletableFuture<Reply>();
        result.whenComplete((ignored, failure) -> {
            if (result.isCancelled()) first.cancel(true);
        });
        first.whenComplete((response, failure) -> {
            if (result.isDone()) return;
            report(firstAttempt, preferred, false, response, failure);
            if (failure == null) {
                result.complete(new Reply(response, null));
                return;
            }
            if (!firstAttempt.connectionFailed(rootCause(failure))) {
                result.completeExceptionally(failure);
                return;
            }
            Version alternate = preferred == Version.HTTP_2 ? Version.HTTP_1_1 : Version.HTTP_2;
            var secondAttempt = new DungeonQuickViewAttempt(System::nanoTime);
            CompletableFuture<QcaApiClient.Response> retry;
            try {
                synchronized (this) {
                    if (requestSession != session || result.isDone() || !retryAllowed.getAsBoolean()) {
                        result.completeExceptionally(failure);
                        return;
                    }
                    retry = gateway.fetch(target, floor, alternate, secondAttempt::receivedHeaders);
                }
            } catch (RuntimeException exception) {
                result.completeExceptionally(exception);
                return;
            }
            result.whenComplete((ignored, error) -> {
                if (result.isCancelled()) retry.cancel(true);
            });
            retry.whenComplete((next, error) -> {
                if (result.isDone()) return;
                report(secondAttempt, alternate, true, next, error);
                if (error != null) result.completeExceptionally(error);
                else result.complete(new Reply(next, alternate));
            });
        });
        return result;
    }

    private void report(DungeonQuickViewAttempt attempt, Version preferred, boolean retry,
                        QcaApiClient.Response response, Throwable failure) {
        try {
            String line = attempt.diagnostic(preferred, retry,
                    response == null ? 0 : response.statusCode(), rootCause(failure));
            if (!line.isEmpty()) diagnostics.accept(line);
        } catch (RuntimeException ignored) {
            // A broken log sink must never strand the shared future or prevent recovery.
        }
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
            preferFallbackUntil = Instant.MIN;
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
        if (response.statusCode() == 504 && code.equals("QUICK_VIEW_TIMEOUT") && retryAfter == 0) {
            scope = DungeonQuickViewException.Scope.REQUEST;
        }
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
    private record Reply(QcaApiClient.Response response, Version retryVia) { }

    @FunctionalInterface
    interface Gateway {
        CompletableFuture<QcaApiClient.Response> fetch(String target, String floor, Version preferred,
                                                      Consumer<HttpResponse.ResponseInfo> onHeaders);
    }
}
