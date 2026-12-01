package com.parceltrack.parcel;

import com.parceltrack.parcel.TrackingRateLimiter.Decision;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Unit tests for the public tracking rate limit, using a clock the test controls. */
class TrackingRateLimiterTest {

    /** A clock that only moves when the test moves it. */
    private static final class TestClock extends Clock {
        private Instant now = Instant.parse("2026-12-01T00:00:00Z");
        void advance(Duration d) { now = now.plus(d); }
        @Override public Instant instant() { return now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
    }

    private final TestClock clock = new TestClock();
    private final TrackingRateLimiter limiter = new TrackingRateLimiter(10, Duration.ofSeconds(60), clock);

    @Test
    void tenLookupsAreAllowedThenTheEleventhIsRefusedAndAuditedOnce() {
        for (int i = 0; i < 10; i++) {
            assertThat(limiter.check("10.0.0.1")).isEqualTo(Decision.ALLOWED);
        }
        assertThat(limiter.check("10.0.0.1")).isEqualTo(Decision.REFUSED_FIRST);
        assertThat(limiter.check("10.0.0.1")).isEqualTo(Decision.REFUSED);
        assertThat(limiter.check("10.0.0.1")).isEqualTo(Decision.REFUSED);
    }

    @Test
    void theLimitResetsWhenTheWindowEnds() {
        for (int i = 0; i < 11; i++) {
            limiter.check("10.0.0.1");
        }
        clock.advance(Duration.ofSeconds(59));
        assertThat(limiter.check("10.0.0.1")).isEqualTo(Decision.REFUSED);
        clock.advance(Duration.ofSeconds(1));
        assertThat(limiter.check("10.0.0.1")).isEqualTo(Decision.ALLOWED);
    }

    @Test
    void eachClientHasItsOwnCount() {
        for (int i = 0; i < 11; i++) {
            limiter.check("10.0.0.1");
        }
        assertThat(limiter.check("10.0.0.2")).isEqualTo(Decision.ALLOWED);
    }

    @Test
    void aMissingAddressIsStillLimited() {
        for (int i = 0; i < 10; i++) {
            assertThat(limiter.check(null)).isEqualTo(Decision.ALLOWED);
        }
        assertThat(limiter.check("")).isEqualTo(Decision.REFUSED_FIRST);
    }

    @Test
    void parallelRequestsFromOneClientCannotGetPastTheLimit() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Decision>> calls = new ArrayList<>();
            for (int i = 0; i < 100; i++) {
                calls.add(() -> limiter.check("10.0.0.9"));
            }
            long allowed = 0;
            for (Future<Decision> f : pool.invokeAll(calls)) {
                if (f.get() == Decision.ALLOWED) {
                    allowed++;
                }
            }
            assertThat(allowed).isEqualTo(10);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void aBrokenConfigurationIsRejectedAtStartup() {
        assertThatThrownBy(() -> new TrackingRateLimiter(0, Duration.ofSeconds(60), clock))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TrackingRateLimiter(10, Duration.ZERO, clock))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
