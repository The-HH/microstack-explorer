package ee.microstack.access.security;

import static ee.microstack.access.constants.AccessApiConstants.MAX_REFRESH_TOKEN_LIFETIME_SECONDS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ee.microstack.access.persistence.entity.RefreshTokenEntity;
import ee.microstack.access.persistence.repository.AccessUserJpaRepository;
import ee.microstack.access.persistence.repository.RefreshTokenJpaRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(properties = "security.refresh-token.expires-in-seconds=3600")
@ActiveProfiles("test")
class RefreshTokenServiceTest {
    private static final String SUBJECT = "test-user-1";

    @Autowired private RefreshTokenService service;

    @Autowired private AccessUserJpaRepository users;

    @Autowired private RefreshTokenJpaRepository refreshTokens;

    @Autowired private Clock clock;

    @BeforeEach
    void clearRefreshTokens() {
        refreshTokens.deleteAll();
    }

    @Test
    void storesOnlyTokenHashAndAppliesConfiguredLifetime() throws Exception {
        Instant beforeIssue = clock.instant();
        RefreshTokenService.IssuedToken issued = service.issue(SUBJECT);
        String token = issued.refreshToken();

        RefreshTokenEntity stored = refreshTokens.findBySubject(SUBJECT).orElseThrow();
        String storedHash = stored.getTokenHash();
        Instant expiresAt = stored.getExpiresAt();

        assertNotEquals(token, storedHash);
        assertEquals(sha256(token), storedHash);
        assertEquals(beforeIssue.getEpochSecond() + 3_600, expiresAt.getEpochSecond());
        assertEquals(issued.sessionId(), stored.getSessionId());
        assertTrue(service.isSessionActive(SUBJECT, issued.sessionId()));
    }

    @Test
    void rotatesTokenOnceAndRevokesTheCurrentToken() {
        String previousSession = service.issue(SUBJECT).refreshToken();
        RefreshTokenService.IssuedToken issued = service.issue(SUBJECT);
        String original = issued.refreshToken();

        assertNull(service.rotate(previousSession), "A new login invalidates the previous session");

        RefreshTokenService.Rotation rotation = service.rotate(original);

        assertNotEquals(original, rotation.refreshToken());
        assertTrue(rotation.rotated());
        assertEquals(issued.sessionId(), rotation.sessionId());
        RefreshTokenService.Rotation replay = service.rotate(original);
        assertNotNull(replay);
        assertFalse(replay.rotated());
        assertNull(replay.refreshToken(), "A replay must not replace the rotated cookie");
        assertEquals(new RefreshTokenService.Identity(SUBJECT, "USER"), replay.identity());

        RefreshTokenEntity rotated = refreshTokens.findBySubject(SUBJECT).orElseThrow();
        rotated.setPreviousTokenValidUntil(clock.instant().minusSeconds(1));
        refreshTokens.save(rotated);
        assertNull(
                service.rotate(original), "The previous token must expire after the grace window");

        service.revoke(original);
        assertEquals(0, countRefreshTokens());
        assertFalse(service.isSessionActive(SUBJECT, issued.sessionId()));
    }

    @Test
    void concurrentLoginsLeaveOnlyOneUsableRefreshToken() throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<String> first = executor.submit(() -> issueAfter(start, ready));
            Future<String> second = executor.submit(() -> issueAfter(start, ready));

            assertTrue(ready.await(5, TimeUnit.SECONDS), "Both login tasks should be ready");
            start.countDown();

            String firstToken = first.get(5, TimeUnit.SECONDS);
            String secondToken = second.get(5, TimeUnit.SECONDS);
            String storedHash = refreshTokens.findBySubject(SUBJECT).orElseThrow().getTokenHash();

            assertEquals(1, countRefreshTokens());
            assertTrue(
                    storedHash.equals(sha256(firstToken)) || storedHash.equals(sha256(secondToken)),
                    "The stored session must belong to one of the completed logins");

            String supersededToken =
                    storedHash.equals(sha256(firstToken)) ? secondToken : firstToken;
            assertNull(service.rotate(supersededToken), "The superseded login must be invalid");
        }
    }

    @Test
    void rejectsExpiredAndUnknownTokensAndInvalidConfiguredLifetime() {
        String expired = service.issue(SUBJECT).refreshToken();
        RefreshTokenEntity token = refreshTokens.findBySubject(SUBJECT).orElseThrow();
        token.setExpiresAt(clock.instant().minusSeconds(1));
        refreshTokens.save(token);

        assertNull(service.rotate(expired));
        assertNull(service.rotate("unknown-token"));
        assertNull(service.rotate(null));
        assertThrows(
                IllegalArgumentException.class,
                () -> new RefreshTokenService(users, refreshTokens, clock, 0, 5));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new RefreshTokenService(
                                users,
                                refreshTokens,
                                clock,
                                MAX_REFRESH_TOKEN_LIFETIME_SECONDS + 1,
                                5));
    }

    private long countRefreshTokens() {
        return refreshTokens.count();
    }

    private String issueAfter(CountDownLatch start, CountDownLatch ready)
            throws InterruptedException {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Timed out waiting for concurrent login start");
        }
        return service.issue(SUBJECT).refreshToken();
    }

    private String sha256(String token) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
