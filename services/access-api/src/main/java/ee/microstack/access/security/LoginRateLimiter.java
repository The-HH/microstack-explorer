package ee.microstack.access.security;

import ee.microstack.access.persistence.entity.LoginAttemptEntity;
import ee.microstack.access.persistence.repository.LoginAttemptJpaRepository;
import ee.microstack.access.persistence.repository.LoginRateLimitLockJpaRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class LoginRateLimiter {
    private final Clock clock;
    private final int maxAttempts;
    private final int maxIpAttempts;
    private final Duration window;
    private final LoginAttemptJpaRepository attempts;
    private final LoginRateLimitLockJpaRepository locks;

    public LoginRateLimiter(
            Clock clock,
            LoginAttemptJpaRepository attempts,
            LoginRateLimitLockJpaRepository locks,
            @Value("${security.login-rate-limit.max-attempts}") int maxAttempts,
            @Value("${security.login-rate-limit.max-ip-attempts}") int maxIpAttempts,
            @Value("${security.login-rate-limit.window-seconds}") long windowSeconds) {
        if (maxAttempts < 1 || maxIpAttempts < 1 || windowSeconds < 1) {
            throw new IllegalArgumentException("Login rate-limit settings must be positive");
        }
        this.clock = clock;
        this.attempts = attempts;
        this.locks = locks;
        this.maxAttempts = maxAttempts;
        this.maxIpAttempts = maxIpAttempts;
        this.window = Duration.ofSeconds(windowSeconds);
    }

    @Transactional
    public Optional<Permit> tryAcquire(String clientAddress, String username) {
        String address = normalizeAddress(clientAddress);
        String loginName = username == null ? "" : username;
        String ipKey = hash(address);
        String usernameKey = hash(loginName);
        locks.findByIdForUpdate(1)
                .orElseThrow(() -> new IllegalStateException("Login rate-limit lock is missing"));
        Instant now = clock.instant();
        Instant cutoff = now.minus(window);
        attempts.deleteExpired(cutoff);
        long usernameAttempts = attempts.countByUsernameKeyAndAttemptedAtAfter(usernameKey, cutoff);
        long ipAttempts = attempts.countByIpKeyAndAttemptedAtAfter(ipKey, cutoff);
        if (usernameAttempts >= maxAttempts || ipAttempts >= maxIpAttempts) {
            return Optional.empty();
        }

        String attemptId = UUID.randomUUID().toString();
        attempts.save(new LoginAttemptEntity(attemptId, ipKey, usernameKey, now));
        return Optional.of(new Permit(attemptId));
    }

    @Transactional
    public void release(Permit permit) {
        locks.findByIdForUpdate(1)
                .orElseThrow(() -> new IllegalStateException("Login rate-limit lock is missing"));
        attempts.deleteById(permit.attemptId());
    }

    private String normalizeAddress(String clientAddress) {
        return clientAddress == null || clientAddress.isBlank() ? "unknown" : clientAddress;
    }

    private String hash(String value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    public record Permit(String attemptId) {}
}
