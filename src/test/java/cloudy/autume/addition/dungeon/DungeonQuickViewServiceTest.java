package cloudy.autume.addition.dungeon;

import cloudy.autume.addition.network.QcaApiClient;
import org.junit.jupiter.api.Test;

import java.net.ConnectException;
import java.net.http.HttpClient.Version;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpHeaders;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DungeonQuickViewServiceTest {
    @Test
    void coalescesConcurrentRequestsForTheSamePlayerAndFloor() {
        FakeGateway gateway = new FakeGateway();
        DungeonQuickViewService service = new DungeonQuickViewService(gateway,
                Clock.fixed(Instant.parse("2026-09-04T00:00:00Z"), ZoneOffset.UTC));
        CompletableFuture<DungeonQuickViewSnapshot> first = service.load("GhostsTM", "M7");
        CompletableFuture<DungeonQuickViewSnapshot> second = service.load("GhostsTM", "M7");
        assertSame(first, second);
        assertEquals(1, gateway.calls);
        gateway.future.complete(new QcaApiClient.Response(503, "{}", Map.of()));
    }

    @Test
    void resetCancelsTheUnderlyingTransport() {
        FakeGateway gateway = new FakeGateway();
        DungeonQuickViewService service = new DungeonQuickViewService(gateway,
                Clock.fixed(Instant.parse("2026-09-04T00:00:00Z"), ZoneOffset.UTC));
        CompletableFuture<DungeonQuickViewSnapshot> result = service.load("GhostsTM", "F7");

        service.reset();

        assertTrue(result.isCancelled());
        assertTrue(gateway.future.isCancelled());
    }

    @Test
    void resetDetachesAllPendingLoadsBeforeSynchronousCancellationCallbacks() {
        var first = new CompletableFuture<QcaApiClient.Response>();
        var second = new CompletableFuture<QcaApiClient.Response>();
        var replacement = new CompletableFuture<QcaApiClient.Response>();
        var gateway = new SequencedGateway(first, second, replacement);
        var service = new DungeonQuickViewService(gateway, Clock.systemUTC());
        var one = service.load("GhostsTM", "M7");
        var two = service.loadForAdmission("NewPlayer", "M7");
        one.whenComplete((data, error) -> service.load("GhostsTM", "M7"));

        service.reset();

        assertTrue(one.isCancelled());
        assertTrue(two.isCancelled());
        assertTrue(first.isCancelled());
        assertTrue(second.isCancelled());
        assertFalse(replacement.isDone());
        var fresh = service.load("GhostsTM", "M7");
        assertEquals(3, gateway.calls);
        replacement.complete(new QcaApiClient.Response(200, DungeonQuickViewSnapshotTest.JSON, Map.of()));
        assertSame(fresh.join(), service.cached("GhostsTM", "M7"));
    }

    @Test
    void completedAdmissionMustNotBeReusedInsideCompletionCallbacks() {
        var first = new CompletableFuture<QcaApiClient.Response>();
        var second = new CompletableFuture<QcaApiClient.Response>();
        var gateway = new SequencedGateway(first, second);
        var service = new DungeonQuickViewService(gateway, Clock.systemUTC());
        var again = service.loadForAdmission("GhostsTM", "M7")
                .thenCompose(ignored -> service.loadForAdmission("GhostsTM", "M7"));
        first.complete(new QcaApiClient.Response(200, DungeonQuickViewSnapshotTest.JSON, Map.of()));
        assertEquals(2, gateway.calls);
        assertFalse(again.isDone());
        second.complete(new QcaApiClient.Response(200, DungeonQuickViewSnapshotTest.JSON, Map.of()));
        assertSame(again.join(), service.cached("GhostsTM", "M7"));
    }

    @Test
    void rejectsAValidButDifferentResponsePlayerBeforeCreatingTheKickAction() {
        FakeGateway gateway = new FakeGateway();
        gateway.future.complete(new QcaApiClient.Response(200,
                DungeonQuickViewSnapshotTest.JSON.replace(
                        "\"name\":\"GhostsTM\"", "\"name\":\"OtherPlayer\""), Map.of()));
        DungeonQuickViewService service = new DungeonQuickViewService(gateway,
                Clock.fixed(Instant.parse("2026-09-04T00:00:00Z"), ZoneOffset.UTC));

        CompletionException failure = assertThrows(CompletionException.class,
                () -> service.load("GhostsTM", "F7").join());
        assertTrue(failure.getCause() instanceof DungeonQuickViewException);
    }

    @Test
    void rejectsAResponseBoundToADifferentQueryName() {
        FakeGateway gateway = new FakeGateway();
        gateway.future.complete(new QcaApiClient.Response(200,
                DungeonQuickViewSnapshotTest.JSON.replace(
                        "\"queryName\":\"GhostsTM\"", "\"queryName\":\"OtherPlayer\""), Map.of()));
        DungeonQuickViewService service = new DungeonQuickViewService(gateway,
                Clock.fixed(Instant.parse("2026-09-04T00:00:00Z"), ZoneOffset.UTC));

        CompletionException failure = assertThrows(CompletionException.class,
                () -> service.load("GhostsTM", "M7").join());
        assertTrue(failure.getCause() instanceof DungeonQuickViewException);
    }

    @Test
    void classifiesKnownMissingPlayerResponsesWithoutOpeningAServiceOutage() {
        DungeonQuickViewService service = serviceReturning(404, """
                {"error":{"code":"PLAYER_NOT_FOUND","message":"That Minecraft player does not exist."}}
                """);

        CompletionException failure = assertThrows(CompletionException.class,
                () -> service.load("GhostsTM", "F7").join());
        DungeonQuickViewException problem = (DungeonQuickViewException) failure.getCause();
        assertFalse(problem.isServiceFailure());
        assertEquals("That Minecraft player does not exist.", problem.getMessage());
    }

    @Test
    void treatsAnUnknown404AsAServiceContractFailure() {
        DungeonQuickViewService service = serviceReturning(404, "{\"detail\":\"Not Found\"}");

        CompletionException failure = assertThrows(CompletionException.class,
                () -> service.load("GhostsTM", "M7").join());
        DungeonQuickViewException problem = (DungeonQuickViewException) failure.getCause();
        assertTrue(problem.isServiceFailure());
    }

    @Test
    void exposesFreshSessionCacheWithoutStartingAnotherRequest() {
        DungeonQuickViewService service = serviceReturning(200, DungeonQuickViewSnapshotTest.JSON);

        DungeonQuickViewSnapshot loaded = service.load("GhostsTM", "M7").join();

        assertSame(loaded, service.cached("ghoststm", "m7"));
        assertNull(service.cached("GhostsTM", "F7"));
    }

    @Test
    void admissionLoadBypassesProfileCacheSoAnOldFailureCannotAuthorizeAnAction() {
        String cachedFailure = DungeonQuickViewSnapshotTest.JSON_WITH_REQUIREMENTS.replace(
                "\"floorCompletions\":{\"state\":\"KNOWN\",\"value\":312}",
                "\"floorCompletions\":{\"state\":\"KNOWN\",\"value\":1}");
        CompletableFuture<QcaApiClient.Response> first = CompletableFuture.completedFuture(
                new QcaApiClient.Response(200, cachedFailure, Map.of()));
        CompletableFuture<QcaApiClient.Response> second = new CompletableFuture<>();
        SequencedGateway gateway = new SequencedGateway(first, second);
        DungeonQuickViewService service = new DungeonQuickViewService(gateway,
                Clock.fixed(Instant.parse("2026-09-07T00:00:00Z"), ZoneOffset.UTC));

        DungeonQuickViewSnapshot displaySnapshot = service.load("GhostsTM", "M7").join();
        assertEquals(1L, displaySnapshot.requirementsEvidence().floorCompletions().value());
        assertSame(displaySnapshot, service.cached("GhostsTM", "M7"));

        CompletableFuture<DungeonQuickViewSnapshot> admission =
                service.loadForAdmission("GhostsTM", "M7");

        assertEquals(2, gateway.calls);
        assertFalse(admission.isDone());
        // The old result remains usable for Profile presentation, but the
        // admission path is waiting for a new acquisition instead of using it.
        assertSame(displaySnapshot, service.cached("GhostsTM", "M7"));

        second.complete(new QcaApiClient.Response(200,
                DungeonQuickViewSnapshotTest.JSON_WITH_REQUIREMENTS, Map.of()));
        DungeonQuickViewSnapshot decisionSnapshot = admission.join();
        assertEquals(312L,
                decisionSnapshot.requirementsEvidence().floorCompletions().value());
        assertSame(decisionSnapshot, service.cached("GhostsTM", "M7"));
    }

    @Test
    void retriesOneConnectionTimeoutAndKeepsBothCallersOnOneProfile() {
        var first = new CompletableFuture<QcaApiClient.Response>();
        var second = new CompletableFuture<QcaApiClient.Response>();
        var gateway = new SequencedGateway(first, second);
        var service = new DungeonQuickViewService(gateway, Clock.systemUTC());
        var view = service.load("GhostsTM", "M7");
        first.completeExceptionally(new CompletionException(new HttpConnectTimeoutException("connect")));
        assertEquals(2, gateway.calls);
        assertSame(view, service.loadForAdmission("GhostsTM", "M7"));
        assertFalse(view.isDone());
        second.complete(new QcaApiClient.Response(200, DungeonQuickViewSnapshotTest.JSON_WITH_REQUIREMENTS, Map.of()));
        assertEquals("GhostsTM", view.join().playerName());
        assertSame(view.join(), service.cached("GhostsTM", "M7"));
        assertEquals(List.of(Version.HTTP_2, Version.HTTP_1_1), gateway.pools);
    }

    @Test
    void successfulFallbackIsReusedUntilExpiryWithoutBackgroundProbesOrSlidingRenewal() {
        var clock = new TestClock();
        var gateway = new SequencedGateway(
                CompletableFuture.failedFuture(new ConnectException("refused")),
                success(), success(), success());
        var service = new DungeonQuickViewService(gateway, clock);
        service.load("GhostsTM", "M7").join();
        clock.now = clock.now.plus(DungeonQuickViewService.FALLBACK_TTL).minusMillis(1);
        service.loadForAdmission("GhostsTM", "M7").join();
        clock.now = clock.now.plusMillis(1);
        assertEquals(3, gateway.calls);
        service.loadForAdmission("GhostsTM", "M7").join();
        assertEquals(List.of(Version.HTTP_2, Version.HTTP_1_1,
                Version.HTTP_1_1, Version.HTTP_2), gateway.pools);
    }

    @Test
    void failingPreferredFallbackCanSpecificallyRecoverOnThePrimary() {
        var gateway = new SequencedGateway(
                CompletableFuture.failedFuture(new HttpConnectTimeoutException("connect")), success(),
                CompletableFuture.failedFuture(new ConnectException("connect")), success(), success());
        var service = new DungeonQuickViewService(gateway, new TestClock());
        for (int i = 0; i < 3; ++i) service.loadForAdmission("GhostsTM", "M7").join();
        assertEquals(List.of(Version.HTTP_2, Version.HTTP_1_1,
                Version.HTTP_1_1, Version.HTTP_2, Version.HTTP_2), gateway.pools);
    }

    @Test
    void incorrectOrInvalidRetryResponsesDoNotPromoteTheFallbackOrPopulateTheCache() {
        for (String body : List.of("{", DungeonQuickViewSnapshotTest.JSON.replace("GhostsTM", "OtherUser"))) {
            var gateway = new SequencedGateway(
                    CompletableFuture.failedFuture(new ConnectException("connect")),
                    CompletableFuture.completedFuture(new QcaApiClient.Response(200, body, Map.of())),
                    success());
            var service = new DungeonQuickViewService(gateway, new TestClock());
            assertThrows(CompletionException.class, () -> service.load("GhostsTM", "M7").join());
            assertNull(service.cached("GhostsTM", "M7"));
            service.load("GhostsTM", "M7").join();
            assertEquals(List.of(Version.HTTP_2, Version.HTTP_1_1, Version.HTTP_2), gateway.pools);
        }
    }

    @Test
    void evenAConnectExceptionAfterHeadersIsNeverReplayedAndDiagnosticsStayAnonymous() {
        var lines = new ArrayList<String>();
        var service = new DungeonQuickViewService((name, floor, preferred, headers) -> {
            headers.accept(new Received(503, HttpHeaders.of(Map.of(
                    "Server-Timing", List.of("app;dur=42.1"), "Private", List.of("GhostsTM")),
                    (key, value) -> true), Version.HTTP_1_1));
            return CompletableFuture.failedFuture(new ConnectException("GhostsTM https://127.0.0.1/api-key"));
        }, Clock.systemUTC(), () -> true, lines::add);
        assertThrows(CompletionException.class, () -> service.load("GhostsTM", "M7").join());
        assertEquals(1, lines.size());
        var line = lines.getFirst();
        assertTrue(line.contains("phase=body"));
        assertTrue(line.contains("preferred=HTTP_2 protocol=HTTP_1_1"));
        assertTrue(line.contains("status=503"));
        assertTrue(line.contains("appMs=42.1"));
        assertFalse(line.contains("GhostsTM"));
        assertFalse(line.contains("127.0.0.1"));
        assertFalse(line.contains("api-key"));
    }

    @Test
    void diagnosticsFailuresNeverStrandARecoveryOrAnHttpError() {
        var gateway = new SequencedGateway(
                CompletableFuture.failedFuture(new ConnectException("connect")), success(),
                CompletableFuture.completedFuture(new QcaApiClient.Response(429, "{}", Map.of())));
        var service = new DungeonQuickViewService(gateway, new TestClock(), () -> true,
                ignored -> { throw new IllegalStateException("test log sink"); });
        var recovered = service.load("GhostsTM", "M7");
        assertTrue(recovered.isDone());
        assertEquals("GhostsTM", recovered.join().playerName());
        var failed = service.loadForAdmission("GhostsTM", "M7");
        assertTrue(failed.isCompletedExceptionally());
        assertEquals(3, gateway.calls);
    }

    @Test
    void logsRecoveryAndFailuresWithoutTheServerBodyOrNormalRequestNoise() {
        var lines = new ArrayList<String>();
        var gateway = new SequencedGateway(
                success(), CompletableFuture.failedFuture(new ConnectException("GhostsTM")), success(),
                CompletableFuture.completedFuture(new QcaApiClient.Response(429,
                        "{\"error\":{\"message\":\"SecretMessage\"}}", Map.of())));
        var service = new DungeonQuickViewService(gateway, new TestClock(), () -> true, lines::add);
        service.loadForAdmission("GhostsTM", "M7").join();
        assertTrue(lines.isEmpty());
        service.loadForAdmission("GhostsTM", "M7").join();
        assertThrows(CompletionException.class, () -> service.loadForAdmission("GhostsTM", "M7").join());
        assertEquals(3, lines.size());
        assertTrue(lines.get(0).contains("phase=connect"));
        assertTrue(lines.get(1).contains("attempt=2 preferred=HTTP_1_1"));
        assertTrue(lines.get(2).contains("phase=status"));
        assertTrue(lines.get(2).contains("status=429"));
        assertFalse(lines.toString().contains("GhostsTM"));
        assertFalse(lines.toString().contains("SecretMessage"));
    }

    @Test
    void stalledConnectionRetriesAtMostOnceAndNeverBlocksTheNextNinePlayers() {
        for (boolean connect : List.of(false, true)) {
            var gate = new DungeonQuickViewFailureGate(Duration.ofSeconds(30));
            var names = new java.util.ArrayList<String>();
            var service = new DungeonQuickViewService((name, floor, preferred, headers) -> {
                names.add(name);
                if (name.equals("Player0")) return CompletableFuture.failedFuture(connect
                        ? new HttpConnectTimeoutException("connect") : new HttpTimeoutException("response"));
                String body = DungeonQuickViewSnapshotTest.JSON_WITH_REQUIREMENTS.replace("GhostsTM", name);
                return CompletableFuture.completedFuture(new QcaApiClient.Response(200, body, Map.of()));
            }, Clock.systemUTC());
            for (int i = 0; i < 10; i++) {
                long now = Duration.ofSeconds(i * 4L).toNanos();
                assertTrue(gate.allowRequest(now));
                var result = service.loadForAdmission("Player" + i, "M7");
                if (i == 0) {
                    var failure = assertThrows(CompletionException.class, result::join);
                    var problem = (DungeonQuickViewException) failure.getCause();
                    assertFalse(problem.isServiceFailure());
                    gate.recordFailure(problem, now);
                } else {
                    assertEquals("Player" + i, result.join().playerName());
                    gate.recordSuccess();
                }
            }
            assertEquals(connect ? 11 : 10, names.size());
        }
    }

    @Test
    void cancellationAndServerBackoffAlsoApplyDuringAConnectionRetry() {
        var first = new CompletableFuture<QcaApiClient.Response>();
        var retry = new CompletableFuture<QcaApiClient.Response>();
        var gateway = new SequencedGateway(first, retry);
        var service = new DungeonQuickViewService(gateway, Clock.systemUTC());
        var pending = service.load("GhostsTM", "M7");
        first.completeExceptionally(new HttpConnectTimeoutException("connect"));
        service.reset();
        assertTrue(pending.isCancelled());
        assertTrue(retry.isCancelled());
        assertNull(service.cached("GhostsTM", "M7"));

        var blocked = new FakeGateway();
        var loading = new DungeonQuickViewService(blocked, Clock.systemUTC(), () -> false)
                .load("GhostsTM", "M7");
        blocked.future.completeExceptionally(new HttpConnectTimeoutException("connect"));
        assertThrows(CompletionException.class, loading::join);
        assertEquals(1, blocked.calls);
    }

    @Test
    void missingOrMismatchedProfilesDoNotSuppressAnUnrelatedLookup() {
        for (var client : List.of(
                serviceReturning(404, "{\"error\":{\"code\":\"UPSTREAM_NOT_FOUND\"}}"),
                serviceReturning(200, "{"),
                serviceReturning(200, DungeonQuickViewSnapshotTest.JSON_WITH_REQUIREMENTS))) {
            var failure = assertThrows(CompletionException.class, () -> client.load("OtherUser", "M7").join());
            assertFalse(((DungeonQuickViewException) failure.getCause()).isServiceFailure());
        }
    }

    @Test
    void explicitServerRetryAfterSurvivesLateSuccessAndNeverRetriesAnHttpStatus() {
        for (int status : List.of(429, 503)) {
            var gate = new DungeonQuickViewFailureGate(Duration.ofSeconds(30));
            var gateway = new FakeGateway();
            var result = new DungeonQuickViewService(gateway, Clock.systemUTC()).load("GhostsTM", "M7");
            int delay = status == 429 ? 17 : 60;
            gateway.future.complete(new QcaApiClient.Response(status,
                    status == 429 ? "{}" : "{\"error\":{\"retryAfterSeconds\":60}}",
                    status == 429 ? Map.of("rEtRy-AfTeR", List.of("17")) : Map.of()));
            var failure = assertThrows(CompletionException.class, result::join);
            var problem = (DungeonQuickViewException) failure.getCause();
            assertTrue(gate.recordFailure(problem, 0));
            assertEquals(delay * 1000L, gate.remainingMillis(0));
            assertEquals(1, gateway.calls);
            gate.recordSuccess();
            long end = Duration.ofSeconds(delay).toNanos();
            assertFalse(gate.allowRequest(end - 1));
            assertTrue(gate.allowRequest(end));
        }
    }

    @Test
    void onlyTheExactSingleLookupDeadlineWithoutAnExplicitDelayIsRequestScoped() {
        for (int status : List.of(503, 504)) {
            for (String code : List.of("QUICK_VIEW_TIMEOUT", "UPSTREAM_TEMPORARY_FAILURE", "quick_view_timeout")) {
                for (String delay : List.of("none", "header", "json")) {
                    var gateway = new FakeGateway();
                    gateway.future.complete(new QcaApiClient.Response(status,
                            "{\"error\":{\"code\":\"" + code + "\""
                                    + (delay.equals("json") ? ",\"retryAfterSeconds\":17" : "") + "}}",
                            delay.equals("header") ? Map.of("Retry-After", List.of("17")) : Map.of()));
                    var service = new DungeonQuickViewService(gateway, Clock.systemUTC());
                    var failure = assertThrows(CompletionException.class, () -> service.load("GhostsTM", "M7").join());
                    var problem = (DungeonQuickViewException) failure.getCause();
                    boolean isolated = status == 504 && code.equals("QUICK_VIEW_TIMEOUT") && delay.equals("none");
                    assertEquals(!isolated, problem.isServiceFailure());
                    assertEquals(delay.equals("none") ? 0 : 17, problem.retryAfterSeconds());
                    assertEquals(1, gateway.calls);
                }
            }
        }
    }

    private static DungeonQuickViewService serviceReturning(int status, String body) {
        return new DungeonQuickViewService(
                (target, floor, preferred, headers) -> CompletableFuture.completedFuture(
                        new QcaApiClient.Response(status, body, Map.of())),
                Clock.fixed(Instant.parse("2026-09-07T00:00:00Z"), ZoneOffset.UTC));
    }

    private static CompletableFuture<QcaApiClient.Response> success() {
        return CompletableFuture.completedFuture(new QcaApiClient.Response(
                200, DungeonQuickViewSnapshotTest.JSON, Map.of()));
    }

    private record Received(int statusCode, HttpHeaders headers, Version version)
            implements HttpResponse.ResponseInfo { }

    private static final class TestClock extends Clock {
        private Instant now = Instant.parse("2026-09-07T00:00:00Z");
        @Override public Instant instant() { return now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
    }

    private static final class FakeGateway implements DungeonQuickViewService.Gateway {
        private final CompletableFuture<QcaApiClient.Response> future = new CompletableFuture<>();
        private int calls;
        @Override
        public CompletableFuture<QcaApiClient.Response> fetch(
                String target, String floor, Version preferred, Consumer<HttpResponse.ResponseInfo> onHeaders) {
            calls++;
            return future;
        }
    }

    private static final class SequencedGateway implements DungeonQuickViewService.Gateway {
        private final Queue<CompletableFuture<QcaApiClient.Response>> responses;
        private final List<Version> pools = new ArrayList<>();
        private int calls;

        @SafeVarargs
        private SequencedGateway(CompletableFuture<QcaApiClient.Response>... responses) {
            this.responses = new ArrayDeque<>(java.util.List.of(responses));
        }

        @Override
        public CompletableFuture<QcaApiClient.Response> fetch(
                String target, String floor, Version preferred, Consumer<HttpResponse.ResponseInfo> onHeaders) {
            calls++;
            pools.add(preferred);
            return responses.remove();
        }
    }
}
