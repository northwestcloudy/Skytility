package cloudy.autume.addition.dungeon;

import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.http.HttpClient.Version;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpHeaders;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/** Per-attempt observations. Keep only bounded metrics, never URLs, header text or exception messages. */
final class DungeonQuickViewAttempt {
    private static final long SLOW_NANOS = Duration.ofSeconds(5).toNanos();
    private static final Pattern APP_DURATION = Pattern.compile("app\\s*;\\s*dur=([0-9]{1,5}(?:\\.[0-9]{1,3})?)");

    private final LongSupplier nanos;
    private final long start;
    private volatile Headers headers;

    DungeonQuickViewAttempt(LongSupplier nanos) {
        this.nanos = nanos;
        this.start = nanos.getAsLong();
    }

    void receivedHeaders(HttpResponse.ResponseInfo info) {
        headers = new Headers(nanos.getAsLong(), info.statusCode(), info.version(), appMillis(info.headers()));
    }

    // Java HttpClient exposes no "connected" event. Only affirmative connection failures
    // before headers are safe to replay. A generic timeout may already have reached the server.
    boolean connectionFailed(Throwable cause) {
        return headers == null && (cause instanceof HttpConnectTimeoutException
                || cause instanceof ConnectException || cause instanceof NoRouteToHostException);
    }

    String diagnostic(Version preferred, boolean retry, int status, Throwable cause) {
        Headers head = headers;
        long elapsed = nanos.getAsLong() - start;
        if (cause instanceof CancellationException
                || (cause == null && status == 200 && !retry && elapsed < SLOW_NANOS)) return "";
        String phase;
        if (cause == null) phase = status == 200 ? "complete" : "status";
        else if (head != null) phase = "body";
        else phase = connectionFailed(cause) ? "connect" : "await_headers";
        String result = cause == null ? "response" : cause instanceof HttpTimeoutException ? "timeout" : "failed";
        return "attempt=" + (retry ? 2 : 1) + " preferred=" + preferred
                + " protocol=" + (head == null ? "unknown" : head.protocol)
                + " phase=" + phase + " result=" + result
                + " status=" + (head == null ? status : head.status)
                + " elapsedMs=" + TimeUnit.NANOSECONDS.toMillis(elapsed)
                + (head == null ? "" : " headersMs=" + TimeUnit.NANOSECONDS.toMillis(head.time - start)
                + " bodyMs=" + TimeUnit.NANOSECONDS.toMillis(elapsed - (head.time - start))
                + (head.appMs < 0 ? "" : " appMs=" + head.appMs));
    }

    private static double appMillis(HttpHeaders headers) {
        // The backend emits a single metric. Ignore arbitrary values and extra fields.
        var timings = headers.allValues("Server-Timing");
        if (timings.size() != 1 || timings.getFirst().length() > 64) return -1;
        var match = APP_DURATION.matcher(timings.getFirst().trim());
        if (!match.matches()) return -1;
        double value = Double.parseDouble(match.group(1));
        return value <= 60_000 ? value : -1;
    }

    private record Headers(long time, int status, Version protocol, double appMs) { }
}
