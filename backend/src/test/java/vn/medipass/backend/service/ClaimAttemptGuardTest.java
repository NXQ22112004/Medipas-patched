package vn.medipass.backend.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ClaimAttemptGuardTest {
    @Test
    void blocksAfterTheLimitWithinOneMinuteAndForgetsAfterwards() {
        ClaimAttemptGuard guard = new ClaimAttemptGuard(3);
        long t = 1_000_000L;
        assertFalse(guard.recordFailure("doctor-a", t));
        assertFalse(guard.recordFailure("doctor-a", t + 1));
        assertFalse(guard.isBlocked("doctor-a", t + 2));
        assertTrue(guard.recordFailure("doctor-a", t + 3), "the third failure reaches the limit");
        assertTrue(guard.isBlocked("doctor-a", t + 4));
        assertFalse(guard.isBlocked("doctor-b", t + 4), "other doctors are not affected");
        assertFalse(guard.isBlocked("doctor-a", t + 60_004), "the window is one minute");
    }
}
