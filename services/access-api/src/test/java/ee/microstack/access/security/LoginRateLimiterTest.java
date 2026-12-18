package ee.microstack.access.security;

import static org.assertj.core.api.Assertions.assertThat;

import ee.microstack.access.persistence.repository.LoginAttemptJpaRepository;
import ee.microstack.access.persistence.repository.LoginRateLimitLockJpaRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(
        properties = {
            "security.login-rate-limit.max-attempts=2",
            "security.login-rate-limit.max-ip-attempts=4",
            "security.login-rate-limit.window-seconds=60"
        })
@ActiveProfiles("test")
class LoginRateLimiterTest {
    @Autowired
    @Qualifier("loginRateLimiter")
    private LoginRateLimiter limiter;

    @Autowired
    @Qualifier("secondLoginRateLimiter")
    private LoginRateLimiter secondLimiter;

    @Autowired private LoginAttemptJpaRepository attempts;

    @Autowired private MutableClock clock;

    @BeforeEach
    void resetState() {
        attempts.deleteAll();
        clock.set(Instant.parse("2026-11-24T10:00:00Z"));
    }

    @Test
    void limitsFailuresPerClientAndUsernameAndAllowsRequestsAfterWindowExpires() {
        assertThat(limiter.tryAcquire("192.0.2.10", "demo1")).isPresent();
        assertThat(limiter.tryAcquire("192.0.2.10", "demo1")).isPresent();
        assertThat(limiter.tryAcquire("192.0.2.10", "demo1")).isEmpty();
        assertThat(limiter.tryAcquire("192.0.2.10", "demo2")).isPresent();

        var successfulAttempt = limiter.tryAcquire("192.0.2.11", "demo3").orElseThrow();
        limiter.release(successfulAttempt);
        assertThat(limiter.tryAcquire("192.0.2.11", "demo3")).isPresent();

        clock.advance(Duration.ofSeconds(60));
        assertThat(limiter.tryAcquire("192.0.2.10", "demo1")).isPresent();
    }

    @Test
    void enforcesThePerAddressBudgetAcrossDifferentUsernames() {
        assertThat(limiter.tryAcquire("192.0.2.10", "demo1")).isPresent();
        assertThat(limiter.tryAcquire("192.0.2.10", "demo2")).isPresent();
        assertThat(limiter.tryAcquire("192.0.2.10", "demo3")).isPresent();
        assertThat(limiter.tryAcquire("192.0.2.10", "demo4")).isPresent();
        assertThat(limiter.tryAcquire("192.0.2.10", "demo5")).isEmpty();
    }

    @Test
    void concurrentLimiterInstancesShareTheAttemptBudget() throws Exception {
        CountDownLatch ready = new CountDownLatch(8);
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(8)) {
            try {
                List<Future<Boolean>> results = new ArrayList<>();
                IntStream.range(0, 8)
                        .forEach(
                                index ->
                                        results.add(
                                                executor.submit(
                                                        () -> {
                                                            ready.countDown();
                                                            start.await();
                                                            LoginRateLimiter instance =
                                                                    index % 2 == 0
                                                                            ? limiter
                                                                            : secondLimiter;
                                                            return instance.tryAcquire(
                                                                            "192.0.2.20", "demo")
                                                                    .isPresent();
                                                        })));
                ready.await();
                start.countDown();
                long acquired = 0;
                for (var result : results) {
                    if (result.get()) acquired++;
                }
                assertThat(acquired).isEqualTo(2);
            } finally {
                start.countDown();
            }
        }
    }

    @TestConfiguration
    static class ClockConfiguration {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock(Instant.parse("2026-11-24T10:00:00Z"));
        }

        @Bean
        @Primary
        LoginRateLimiter secondLoginRateLimiter(
                Clock clock,
                LoginAttemptJpaRepository attempts,
                LoginRateLimitLockJpaRepository locks,
                @Value("${security.login-rate-limit.max-attempts}") int maxAttempts,
                @Value("${security.login-rate-limit.max-ip-attempts}") int maxIpAttempts,
                @Value("${security.login-rate-limit.window-seconds}") long windowSeconds) {
            return new LoginRateLimiter(
                    clock, attempts, locks, maxAttempts, maxIpAttempts, windowSeconds);
        }
    }

    static final class MutableClock extends Clock {
        private final AtomicReference<Instant> instant;

        MutableClock(Instant initialInstant) {
            instant = new AtomicReference<>(initialInstant);
        }

        void set(Instant value) {
            instant.set(value);
        }

        void advance(Duration duration) {
            instant.updateAndGet(current -> current.plus(duration));
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            if (!ZoneOffset.UTC.equals(zone)) {
                throw new UnsupportedOperationException("Only UTC is supported by this test clock");
            }
            return this;
        }

        @Override
        public Instant instant() {
            return instant.get();
        }
    }
}
