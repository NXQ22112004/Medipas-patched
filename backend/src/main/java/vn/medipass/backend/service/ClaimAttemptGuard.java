package vn.medipass.backend.service;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Limits how many wrong share codes one doctor account can send per minute (BS2-07). Share codes are long
 * random strings and cannot be guessed, but without a limit every wrong attempt adds a QR_REJECTED alert and a
 * script can flood the admin's alert list.
 */
@Component
public class ClaimAttemptGuard {
    private static final long WINDOW_MS = 60_000L;
    private final int limitPerMinute;
    private final Map<String, Deque<Long>> failures = new ConcurrentHashMap<>();

    public ClaimAttemptGuard(@Value("${app.security.claim-failures-per-minute:10}") int limitPerMinute) {
        this.limitPerMinute = Math.max(1, limitPerMinute);
    }

    /** True when this account has already used up its wrong attempts for the current minute. */
    public boolean isBlocked(String accountId, long now) {
        Deque<Long> times = failures.get(accountId);
        if (times == null) return false;
        synchronized (times) {
            prune(times, now);
            return times.size() >= limitPerMinute;
        }
    }

    /** Records one wrong attempt; returns true when this attempt is the one that reaches the limit. */
    public boolean recordFailure(String accountId, long now) {
        Deque<Long> times = failures.computeIfAbsent(accountId, id -> new ArrayDeque<>());
        synchronized (times) {
            prune(times, now);
            times.addLast(now);
            return times.size() == limitPerMinute;
        }
    }

    public void reset(String accountId) {
        failures.remove(accountId);
    }

    private static void prune(Deque<Long> times, long now) {
        while (!times.isEmpty() && now - times.peekFirst() >= WINDOW_MS) times.pollFirst();
    }
}
