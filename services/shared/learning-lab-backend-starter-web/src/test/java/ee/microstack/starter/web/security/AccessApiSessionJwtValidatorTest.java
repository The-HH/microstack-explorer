package ee.microstack.starter.web.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import ee.microstack.starter.web.constants.WebConstants;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class AccessApiSessionJwtValidatorTest {
    private MockRestServiceServer server;
    private RestClient restClient;
    private AtomicLong nanoTime;
    private AccessApiSessionJwtValidator validator;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder =
                RestClient.builder()
                        .baseUrl("http://access-api.test")
                        .requestFactory(new SimpleClientHttpRequestFactory());
        server = MockRestServiceServer.bindTo(builder).build();
        restClient = builder.build();
        nanoTime = new AtomicLong();
        validator = new AccessApiSessionJwtValidator(restClient, nanoTime::get);
    }

    @Test
    void acceptsTokenWhenAccessApiAcceptsItsActiveSession() {
        server.expect(requestTo("http://access-api.test/api/auth/validate-session"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer signed-token"))
                .andRespond(withSuccess());

        assertFalse(validator.validate(activeJwt()).hasErrors());
        server.verify();
    }

    @Test
    void limitsCachedSessionAcceptanceAndLogoutPropagationToOneMinute() {
        assertEquals(Duration.ofSeconds(60), WebConstants.SESSION_VALIDATION_CACHE_TTL);
    }

    @Test
    void reusesSuccessfulSessionValidationUntilTheCacheExpires() {
        server.expect(requestTo("http://access-api.test/api/auth/validate-session"))
                .andRespond(withSuccess());

        assertFalse(validator.validate(activeJwt()).hasErrors());
        assertFalse(validator.validate(activeJwt()).hasErrors());

        server.verify();
    }

    @Test
    void validatesAgainAfterTheCacheExpires() {
        server.expect(requestTo("http://access-api.test/api/auth/validate-session"))
                .andRespond(withSuccess());
        server.expect(requestTo("http://access-api.test/api/auth/validate-session"))
                .andRespond(withSuccess());

        assertFalse(validator.validate(activeJwt()).hasErrors());
        nanoTime.set(WebConstants.SESSION_VALIDATION_CACHE_TTL.toNanos());
        assertFalse(validator.validate(activeJwt()).hasErrors());

        server.verify();
    }

    @Test
    void doesNotExtendCacheLifetimeWhenAccessApiRespondsSlowly() {
        server.expect(requestTo("http://access-api.test/api/auth/validate-session"))
                .andRespond(
                        request -> {
                            nanoTime.set(WebConstants.SESSION_VALIDATION_CACHE_TTL.toNanos());
                            return withSuccess().createResponse(request);
                        });
        server.expect(requestTo("http://access-api.test/api/auth/validate-session"))
                .andRespond(withSuccess());

        assertFalse(validator.validate(activeJwt()).hasErrors());
        assertFalse(validator.validate(activeJwt()).hasErrors());

        server.verify();
    }

    @Test
    void doesNotCacheFailedSessionValidation() {
        server.expect(requestTo("http://access-api.test/api/auth/validate-session"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        server.expect(requestTo("http://access-api.test/api/auth/validate-session"))
                .andRespond(withSuccess());

        assertTrue(validator.validate(activeJwt()).hasErrors());
        assertFalse(validator.validate(activeJwt()).hasErrors());

        server.verify();
    }

    @Test
    void doesNotCacheUnavailableSessionValidation() {
        server.expect(requestTo("http://access-api.test/api/auth/validate-session"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        server.expect(requestTo("http://access-api.test/api/auth/validate-session"))
                .andRespond(withSuccess());

        assertTrue(validator.validate(activeJwt()).hasErrors());
        assertFalse(validator.validate(activeJwt()).hasErrors());

        server.verify();
    }

    @Test
    void doesNotReuseASessionCacheEntryForAnotherSubject() {
        server.expect(requestTo("http://access-api.test/api/auth/validate-session"))
                .andRespond(withSuccess());
        server.expect(requestTo("http://access-api.test/api/auth/validate-session"))
                .andRespond(withSuccess());

        assertFalse(validator.validate(activeJwt("subject-a", "shared-session")).hasErrors());
        assertFalse(validator.validate(activeJwt("subject-b", "shared-session")).hasErrors());

        server.verify();
    }

    @Test
    void evictsLeastRecentlyUsedSessionsWhenTheCacheIsFull() {
        AccessApiSessionJwtValidator smallCacheValidator =
                new AccessApiSessionJwtValidator(restClient, nanoTime::get, 1);
        server.expect(requestTo("http://access-api.test/api/auth/validate-session"))
                .andRespond(withSuccess());
        server.expect(requestTo("http://access-api.test/api/auth/validate-session"))
                .andRespond(withSuccess());
        server.expect(requestTo("http://access-api.test/api/auth/validate-session"))
                .andRespond(withSuccess());

        assertFalse(smallCacheValidator.validate(activeJwt("session-a")).hasErrors());
        assertFalse(smallCacheValidator.validate(activeJwt("session-b")).hasErrors());
        assertFalse(smallCacheValidator.validate(activeJwt("session-a")).hasErrors());

        server.verify();
    }

    @Test
    void createsHttpClientWithTheConfiguredAccessApiBaseUrl() {
        new AccessApiSessionJwtValidator("https://access-api.test", false);
    }

    @Test
    void rejectsTokensWithoutASessionIdWithoutCallingAccessApi() {
        Jwt token =
                Jwt.withTokenValue("signed-token")
                        .header("alg", "HS256")
                        .subject("test-subject")
                        .build();

        assertTrue(validator.validate(token).hasErrors());
        server.verify();
    }

    @Test
    void rejectsTokenWhenAccessApiReportsThatItsSessionIsInactive() {
        server.expect(requestTo("http://access-api.test/api/auth/validate-session"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertTrue(validator.validate(activeJwt()).hasErrors());
        server.verify();
    }

    @Test
    void reportsUnavailableWhenAccessApiReturnsServerError() {
        server.expect(requestTo("http://access-api.test/api/auth/validate-session"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        var result = validator.validate(activeJwt());

        assertTrue(result.hasErrors());
        assertTrue(
                result.getErrors().stream()
                        .anyMatch(
                                error ->
                                        AccessApiSessionJwtValidator
                                                .SESSION_VALIDATION_UNAVAILABLE_ERROR_CODE
                                                .equals(error.getErrorCode())));
        server.verify();
    }

    private Jwt activeJwt() {
        return activeJwt("test-session");
    }

    private Jwt activeJwt(String sessionId) {
        return activeJwt("test-subject", sessionId);
    }

    private Jwt activeJwt(String subject, String sessionId) {
        return Jwt.withTokenValue("signed-token")
                .header("alg", "HS256")
                .subject(subject)
                .claim("sid", sessionId)
                .build();
    }
}
