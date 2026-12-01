package com.parceltrack.parcel;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limits public tracking lookups per client, so tracking numbers cannot be guessed by brute force
 * (OWASP A04 Insecure Design / A07, automated attacks).
 *
 * <p>Fixed window: each client may do {@code maxRequests} lookups per {@code window}. The key is the
 * real connection address ({@code request.getRemoteAddr()}); X-Forwarded-For is never trusted,
 * because anyone can type that header.
 *
 * <p>Limits of this design, written down on purpose: counts live in memory, so they reset when the
 * app restarts and are not shared between several app instances. That is fine for this project,
 * which runs as one instance. No new library is needed.
 */
@Component
public class TrackingRateLimiter {

    /** Upper bound on clients remembered at once, so the map itself cannot be used to fill memory. */
    static final int MAX_TRACKED_CLIENTS = 10_000;

    public enum Decision {
        /** Within the limit: do the lookup. */
        ALLOWED,
        /** First refusal in this window: refuse, and write one audit row. */
        REFUSED_FIRST,
        /** Already refused in this window: refuse quietly, so the audit log is not flooded. */
        REFUSED
    }

    private record Window(Instant start, int count) { }

    private final int maxRequests;
    private final Duration window;
    private final Clock clock;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    @Autowired
    public TrackingRateLimiter(@Value("${app.tracking.rate-limit.max-requests:10}") int maxRequests,
                               @Value("${app.tracking.rate-limit.window-seconds:60}") long windowSeconds) {
        this(maxRequests, Duration.ofSeconds(windowSeconds), Clock.systemUTC());
    }

    TrackingRateLimiter(int maxRequests, Duration window, Clock clock) {
        if (maxRequests < 1 || window.isZero() || window.isNegative()) {
            throw new IllegalArgumentException("Rate limit must allow at least 1 request in a positive window");
        }
        this.maxRequests = maxRequests;
        this.window = window;
        this.clock = clock;
    }

    public long windowSeconds() {
        return window.toSeconds();
    }

    public Decision check(String clientKey) {
        String key = (clientKey == null || clientKey.isBlank()) ? "unknown" : clientKey;
        Instant now = clock.instant();

        if (!windows.containsKey(key) && windows.size() >= MAX_TRACKED_CLIENTS) {
            windows.values().removeIf(w -> expired(w, now));
            if (windows.size() >= MAX_TRACKED_CLIENTS) {
                // Thousands of different clients inside one window is itself an attack: fail closed.
                return Decision.REFUSED;
            }
        }

        // compute() is atomic per key, so two requests at the same moment cannot both slip through.
        Window w = windows.compute(key, (k, old) -> (old == null || expired(old, now))
                ? new Window(now, 1)
                : new Window(old.start(), Math.min(old.count() + 1, maxRequests + 2)));

        if (w.count() <= maxRequests) {
            return Decision.ALLOWED;
        }
        return w.count() == maxRequests + 1 ? Decision.REFUSED_FIRST : Decision.REFUSED;
    }

    private boolean expired(Window w, Instant now) {
        return !now.isBefore(w.start().plus(window));
    }
}
