package ee.microstack.starter.web.security;

import ee.microstack.starter.web.constants.WebConstants;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

public class AccessApiSessionJwtValidator implements OAuth2TokenValidator<Jwt> {
    public static final String SESSION_VALIDATION_UNAVAILABLE_ERROR_CODE =
            "session_validation_unavailable";

    private static final OAuth2Error INVALID_SESSION =
            new OAuth2Error("invalid_token", "Access token session is not active", null);
    private static final OAuth2Error SESSION_VALIDATION_UNAVAILABLE =
            new OAuth2Error(
                    SESSION_VALIDATION_UNAVAILABLE_ERROR_CODE,
                    "Session validation service is unavailable",
                    null);

    private final RestClient restClient;
    private final LongSupplier nanoTime;
    private final int cacheMaxSize;
    private final Map<SessionKey, Long> activeSessions;

    public AccessApiSessionJwtValidator(String accessApiBaseUrl, boolean allowHttp) {
        this(createRestClient(accessApiBaseUrl, allowHttp), System::nanoTime);
    }

    private static RestClient createRestClient(String accessApiBaseUrl, boolean allowHttp) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(WebConstants.ACCESS_API_CONNECT_TIMEOUT);
        requestFactory.setReadTimeout(WebConstants.ACCESS_API_READ_TIMEOUT);
        return RestClient.builder()
                .baseUrl(AccessApiBaseUrl.validate(accessApiBaseUrl, allowHttp))
                .requestFactory(requestFactory)
                .build();
    }

    AccessApiSessionJwtValidator(RestClient restClient) {
        this(restClient, System::nanoTime);
    }

    AccessApiSessionJwtValidator(RestClient restClient, LongSupplier nanoTime) {
        this(restClient, nanoTime, WebConstants.SESSION_VALIDATION_CACHE_MAX_SIZE);
    }

    AccessApiSessionJwtValidator(RestClient restClient, LongSupplier nanoTime, int cacheMaxSize) {
        if (cacheMaxSize < 1) {
            throw new IllegalArgumentException("Session validation cache size must be positive");
        }
        this.restClient = restClient;
        this.nanoTime = nanoTime;
        this.cacheMaxSize = cacheMaxSize;
        this.activeSessions =
                new LinkedHashMap<>(128, 0.75f, true) {
                    @Override
                    protected boolean removeEldestEntry(Map.Entry<SessionKey, Long> eldest) {
                        return size() > AccessApiSessionJwtValidator.this.cacheMaxSize;
                    }
                };
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        String subject = jwt.getSubject();
        String sessionId = jwt.getClaimAsString(WebConstants.SESSION_ID_CLAIM);
        if (sessionId == null) {
            return OAuth2TokenValidatorResult.failure(INVALID_SESSION);
        }
        SessionKey key = new SessionKey(subject, sessionId);
        long validationStartedAt = nanoTime.getAsLong();
        if (isCachedActive(key, validationStartedAt)) {
            return OAuth2TokenValidatorResult.success();
        }
        try {
            restClient
                    .post()
                    .uri(WebConstants.VALIDATE_SESSION_PATH)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt.getTokenValue())
                    .retrieve()
                    .toBodilessEntity();
            cacheActive(key, validationStartedAt);
            return OAuth2TokenValidatorResult.success();
        } catch (HttpClientErrorException.Unauthorized exception) {
            synchronized (activeSessions) {
                activeSessions.remove(key);
            }
            return OAuth2TokenValidatorResult.failure(INVALID_SESSION);
        } catch (RestClientException exception) {
            return OAuth2TokenValidatorResult.failure(SESSION_VALIDATION_UNAVAILABLE);
        }
    }

    private boolean isCachedActive(SessionKey key, long now) {
        synchronized (activeSessions) {
            Long expiresAt = activeSessions.get(key);
            if (expiresAt == null) {
                return false;
            }
            if (expiresAt - now > 0) {
                return true;
            }
            activeSessions.remove(key);
            return false;
        }
    }

    private void cacheActive(SessionKey key, long validationStartedAt) {
        long expiresAt = validationStartedAt + WebConstants.SESSION_VALIDATION_CACHE_TTL.toNanos();
        if (expiresAt - nanoTime.getAsLong() <= 0) {
            return;
        }
        synchronized (activeSessions) {
            activeSessions.put(key, expiresAt);
        }
    }

    private record SessionKey(String subject, String sessionId) {}
}
