package dev.codetrack.execution;

import dev.codetrack.common.ApiExceptionHandler.TooManyRequestsException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/** Per-user fixed-window limiter plus a one-job-at-a-time guard, so one account cannot flood the sandbox. In-memory (single instance); Redis in P7. */
@Component
public class UserRateLimiter {
    private record Window(long start, int count) {}
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final Set<Long> inFlight = ConcurrentHashMap.newKeySet();

    public void check(long userId, String bucket, int perMinute) {
        long now = System.currentTimeMillis();
        if (windows.size() > 20_000) windows.entrySet().removeIf(e -> now - e.getValue().start() > 60_000);
        Window w = windows.compute(userId + "|" + bucket, (k, o) -> o == null || now - o.start() >= 60_000 ? new Window(now, 1) : new Window(o.start(), o.count() + 1));
        if (w.count() > perMinute) throw new TooManyRequestsException("Too many " + bucket + " requests, wait a moment and try again");
    }

    public AutoCloseable acquire(long userId) {
        if (!inFlight.add(userId)) throw new TooManyRequestsException("Your previous run is still in progress");
        return () -> inFlight.remove(userId);
    }


    /** Test hook: user ids are reused when a test database is reset. */
    public void clear() { windows.clear(); inFlight.clear(); }
}
