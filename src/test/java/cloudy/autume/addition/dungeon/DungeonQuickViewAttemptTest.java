package cloudy.autume.addition.dungeon;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.http.HttpClient.Version;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpHeaders;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DungeonQuickViewAttemptTest {
    @Test
    void unknownProtocolBeforeHeadersAndElapsedTimesAreExplicit() {
        var nanos = new AtomicLong();
        var attempt = new DungeonQuickViewAttempt(nanos::get);
        nanos.set(Duration.ofSeconds(8).toNanos());
        var connect = new HttpConnectTimeoutException("private");
        var timeout = new HttpTimeoutException("private");
        assertTrue(attempt.connectionFailed(connect));
        assertFalse(attempt.connectionFailed(timeout));
        assertFalse(attempt.connectionFailed(new IOException("connect timed out")));
        assertEquals("attempt=1 preferred=HTTP_2 protocol=unknown phase=connect result=timeout status=0 elapsedMs=8000",
                attempt.diagnostic(Version.HTTP_2, false, 0, connect));
        assertTrue(attempt.diagnostic(Version.HTTP_2, false, 0, timeout).contains("phase=await_headers"));
        attempt.receivedHeaders(headers("app;dur=123.4"));
        nanos.set(Duration.ofSeconds(25).toNanos());
        assertFalse(attempt.connectionFailed(connect));
        assertEquals("attempt=1 preferred=HTTP_2 protocol=HTTP_1_1 phase=body result=timeout status=200 "
                        + "elapsedMs=25000 headersMs=8000 bodyMs=17000 appMs=123.4",
                attempt.diagnostic(Version.HTTP_2, false, 0, timeout));
        assertTrue(attempt.diagnostic(Version.HTTP_2, false, 200, null).contains("phase=complete"));
        assertEquals("", attempt.diagnostic(Version.HTTP_2, false, 0, new CancellationException()));
    }

    @Test
    void ignoresOutOfRangeDuplicateOrNonNumericServerTimings() {
        for (var raw : List.of("db;dur=10", "app;dur=NaN", "app;dur=-1", "app;dur=60001",
                "app;dur=12;desc=secret", "app;dur=10,app;dur=20", "app;dur=" + "3".repeat(90))) {
            var attempt = new DungeonQuickViewAttempt(() -> 0);
            attempt.receivedHeaders(headers(raw));
            String line = attempt.diagnostic(Version.HTTP_1_1, true, 200, null);
            assertFalse(line.contains("appMs="));
            assertFalse(line.contains(raw));
        }
    }

    private static Received headers(String value) {
        return new Received(200, HttpHeaders.of(Map.of("SERVER-timing", List.of(value)),
                (key, ignored) -> true), Version.HTTP_1_1);
    }

    private record Received(int statusCode, HttpHeaders headers, Version version)
            implements HttpResponse.ResponseInfo { }
}
