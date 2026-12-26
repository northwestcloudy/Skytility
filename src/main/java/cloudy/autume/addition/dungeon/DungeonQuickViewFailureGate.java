package cloudy.autume.addition.dungeon;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/** Suppresses repeated requests and chat warnings during a quick-view service outage. */
final class DungeonQuickViewFailureGate {
    private final long cooldownNanos;
    private boolean blocked;
    private long blockedAtNanos;
    private long delayNanos;
    private boolean serverBackoff;

    DungeonQuickViewFailureGate(Duration cooldown) {
        if (cooldown == null || cooldown.isNegative() || cooldown.isZero()) {
            throw new IllegalArgumentException("cooldown must be positive");
        }
        cooldownNanos = cooldown.toNanos();
    }

    synchronized boolean allowRequest(long nowNanos) {
        if (!blocked) return true;
        if (nowNanos - blockedAtNanos < delayNanos) return false;
        blocked = false;
        return true;
    }

    synchronized long remainingMillis(long nowNanos) {
        return blocked ? TimeUnit.NANOSECONDS.toMillis(
                Math.max(0L, delayNanos - (nowNanos - blockedAtNanos))) : 0L;
    }

    // Only explicit service failures pause unrelated players. A late success from another
    // in-flight request must not override a server-specified backoff.
    synchronized boolean recordFailure(DungeonQuickViewException problem, long nowNanos) {
        if (!problem.isServiceFailure() || problem.retryAfterSeconds() == 0) {
            return recordFailure(problem.isServiceFailure(), nowNanos);
        }
        boolean notify = allowRequest(nowNanos);
        long delay = Duration.ofSeconds(problem.retryAfterSeconds()).toNanos();
        if (notify || delay > delayNanos - (nowNanos - blockedAtNanos)) {
            blockedAtNanos = nowNanos;
            delayNanos = delay;
        }
        serverBackoff = true;
        blocked = true;
        return notify;
    }

    synchronized boolean recordFailure(boolean serviceFailure, long nowNanos) {
        if (!serviceFailure) return true;
        if (!allowRequest(nowNanos)) return false;
        blocked = true;
        serverBackoff = false;
        delayNanos = cooldownNanos;
        blockedAtNanos = nowNanos;
        return true;
    }

    synchronized void recordSuccess() {
        if (!serverBackoff) blocked = false;
    }

    synchronized void reset() {
        serverBackoff = false;
        blocked = false;
        blockedAtNanos = 0L;
    }
}
