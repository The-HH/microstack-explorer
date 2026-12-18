package ee.microstack.access.security;

import static ee.microstack.access.constants.AccessApiConstants.MAX_REFRESH_ROTATION_GRACE_SECONDS;
import static ee.microstack.access.constants.AccessApiConstants.MAX_REFRESH_TOKEN_LIFETIME_SECONDS;

import ee.microstack.access.persistence.entity.RefreshTokenEntity;
import ee.microstack.access.persistence.repository.AccessUserJpaRepository;
import ee.microstack.access.persistence.repository.RefreshTokenJpaRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RefreshTokenService {
    private final AccessUserJpaRepository users;
    private final RefreshTokenJpaRepository refreshTokens;
    private final Clock clock;
    private final long lifetimeSeconds;
    private final long rotationGraceSeconds;
    private final SecureRandom random = new SecureRandom();

    public RefreshTokenService(
            AccessUserJpaRepository users,
            RefreshTokenJpaRepository refreshTokens,
            Clock clock,
            @Value("${security.refresh-token.expires-in-seconds}") long lifetimeSeconds,
            @Value("${security.refresh-token.rotation-grace-seconds}") long rotationGraceSeconds) {
        if (lifetimeSeconds < 1 || lifetimeSeconds > MAX_REFRESH_TOKEN_LIFETIME_SECONDS) {
            throw new IllegalArgumentException(
                    "Refresh token lifetime must be between 1 and "
                            + MAX_REFRESH_TOKEN_LIFETIME_SECONDS
                            + " seconds");
        }
        if (rotationGraceSeconds < 1 || rotationGraceSeconds > MAX_REFRESH_ROTATION_GRACE_SECONDS) {
            throw new IllegalArgumentException(
                    "Refresh token rotation grace must be between 1 and "
                            + MAX_REFRESH_ROTATION_GRACE_SECONDS
                            + " seconds");
        }
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.clock = clock;
        this.lifetimeSeconds = lifetimeSeconds;
        this.rotationGraceSeconds = rotationGraceSeconds;
    }

    @Transactional
    public IssuedToken issue(String subject) {
        // Locking the user row also serializes replacement when no token row exists yet.
        users.findBySubjectForUpdate(subject)
                .orElseThrow(() -> new IllegalArgumentException("Unknown user subject"));
        Instant now = clock.instant();
        refreshTokens.deleteExpired(now);
        refreshTokens.deleteBySubject(subject);

        String token = randomToken();
        String sessionId = UUID.randomUUID().toString();
        refreshTokens.save(
                new RefreshTokenEntity(
                        hash(token), subject, sessionId, now.plusSeconds(lifetimeSeconds)));
        return new IssuedToken(token, sessionId);
    }

    @Transactional
    public Rotation rotate(String token) {
        if (token == null || token.isBlank()) return null;
        String tokenHash = hash(token);
        Instant now = clock.instant();
        var current = refreshTokens.findCurrentForUpdate(tokenHash, now);
        if (current.isPresent()) {
            RefreshTokenEntity currentToken = current.get();
            Identity identity = identityForSubject(currentToken.getSubject());
            String replacement = randomToken();
            refreshTokens.rotate(
                    tokenHash,
                    hash(replacement),
                    now.plusSeconds(rotationGraceSeconds),
                    now.plusSeconds(lifetimeSeconds));
            return new Rotation(replacement, identity, true, currentToken.getSessionId());
        }

        var previous = refreshTokens.findPreviousForUpdate(tokenHash, now);
        if (previous.isEmpty()) return null;

        // A replay during this short window is treated as a concurrent request. Do not
        // return a cookie here: a late response must never replace the rotated cookie.
        return new Rotation(
                null,
                identityForSubject(previous.get().getSubject()),
                false,
                previous.get().getSessionId());
    }

    @Transactional
    public void revoke(String token) {
        if (token != null && !token.isBlank()) {
            refreshTokens.deleteByCurrentOrPreviousHash(hash(token));
        }
    }

    @Transactional(readOnly = true)
    public boolean isSessionActive(String subject, String sessionId) {
        return subject != null
                && sessionId != null
                && refreshTokens.existsBySubjectAndSessionIdAndExpiresAtAfter(
                        subject, sessionId, clock.instant());
    }

    private Identity identityForSubject(String subject) {
        return users.findById(subject)
                .map(user -> new Identity(user.getSubject(), user.getRole().name()))
                .orElseThrow(
                        () -> new IllegalStateException("Refresh token user no longer exists"));
    }

    public record Identity(String subject, String role) {}

    public record IssuedToken(String refreshToken, String sessionId) {}

    public record Rotation(
            String refreshToken, Identity identity, boolean rotated, String sessionId) {}

    private String randomToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hash(String token) {
        try {
            byte[] digest =
                    MessageDigest.getInstance("SHA-256")
                            .digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
