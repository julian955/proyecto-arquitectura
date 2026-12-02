package ar.edu.uch.ai;

import org.springframework.stereotype.Component;
import java.time.*;
import java.util.*;

@Component
class UsageLimiter {
    private record Bucket(long minute, int count) {}
    private final Map<String, Bucket> buckets = new HashMap<>();
    private final AiSettings settings;
    private final Clock clock;
    private LocalDate day;
    private int dailyCount;
    @org.springframework.beans.factory.annotation.Autowired
    UsageLimiter(AiSettings settings) { this(settings, Clock.systemUTC()); }
    UsageLimiter(AiSettings settings, Clock clock) { this.settings = settings; this.clock = clock; }
    synchronized void acquire(String user, String ip) {
        long minute = clock.millis() / 60000;
        LocalDate now = LocalDate.now(clock);
        if (!now.equals(day)) { day = now; dailyCount = 0; }
        buckets.entrySet().removeIf(e -> e.getValue().minute() != minute);
        String userKey = "u:" + user, ipKey = "i:" + ip;
        if (dailyCount >= settings.globalRequestsPerDay() || buckets.size() >= 10000
                || count(userKey, minute) >= settings.requestsPerMinute()
                || count(ipKey, minute) >= settings.requestsPerIp())
            throw new AiFailure(429, "RATE_LIMIT", "Alcanzaste el límite de consultas. Intentá más tarde.");
        buckets.put(userKey, new Bucket(minute, count(userKey, minute) + 1));
        buckets.put(ipKey, new Bucket(minute, count(ipKey, minute) + 1));
        dailyCount++;
    }
    private int count(String key, long minute) {
        Bucket bucket = buckets.get(key); return bucket == null || bucket.minute() != minute ? 0 : bucket.count();
    }
}
