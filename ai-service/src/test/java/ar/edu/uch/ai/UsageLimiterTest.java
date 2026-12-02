package ar.edu.uch.ai;

import org.junit.jupiter.api.Test;
import java.time.*;
import static org.junit.jupiter.api.Assertions.*;

class UsageLimiterTest {
    AiSettings settings(int users, int ips, int daily) {
        return new AiSettings("gemini", "", "gemini-3.5-flash-lite", "https://generativelanguage.googleapis.com/v1beta", "http://localhost:8082",
                15, 5, 1000, 6, 6000, 24000, 800, 3, users, ips, daily, 4, 4, 2, 50, 20);
    }
    static class MutableClock extends Clock {
        Instant now = Instant.parse("2026-12-01T12:00:00Z");
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
        public Instant instant() { return now; }
    }
    @Test void limitsByValidatedUserEvenAcrossDifferentIps() {
        var limiter = new UsageLimiter(settings(1, 10, 100), new MutableClock());
        limiter.acquire("same-user", "ip1"); assertEquals(429, assertThrows(AiFailure.class, () -> limiter.acquire("same-user", "ip2")).status);
    }
    @Test void limitsIpAcrossDifferentUsers() {
        var limiter = new UsageLimiter(settings(10, 1, 100), new MutableClock());
        limiter.acquire("u1", "same-ip"); assertThrows(AiFailure.class, () -> limiter.acquire("u2", "same-ip"));
    }
    @Test void resetsMinuteWindowButPreservesDailyBudgetUntilNextUtcDay() {
        var clock = new MutableClock(); var limiter = new UsageLimiter(settings(1, 1, 2), clock);
        limiter.acquire("u", "ip"); clock.now = clock.now.plusSeconds(61); limiter.acquire("u", "ip");
        clock.now = clock.now.plusSeconds(61); assertThrows(AiFailure.class, () -> limiter.acquire("new-user", "new-ip"));
        clock.now = clock.now.plusSeconds(86400); assertDoesNotThrow(() -> limiter.acquire("u", "ip"));
    }
}
