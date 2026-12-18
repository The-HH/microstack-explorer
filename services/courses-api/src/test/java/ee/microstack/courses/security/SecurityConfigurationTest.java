package ee.microstack.courses.security;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import ee.microstack.starter.web.security.AccessApiSessionJwtValidator;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityConfigurationTest {
    private static final String SECRET = "test-only-jwt-signing-secret-at-least-32-bytes";
    private static final String ISSUER = "microstack-access-api";
    private static final String AUDIENCE = "microstack-api";

    @Autowired private MockMvc mockMvc;

    @MockitoBean private AccessApiSessionJwtValidator sessionValidator;

    @BeforeEach
    void allowActiveTestSessions() {
        when(sessionValidator.validate(any()))
                .thenReturn(
                        org.springframework.security.oauth2.core.OAuth2TokenValidatorResult
                                .success());
    }

    @Test
    void healthIsPublicAndAllOtherRoutesRequireAuthentication() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mockMvc.perform(get("/api/private")).andExpect(status().isUnauthorized());
    }

    @Test
    void allowsTheCoursesMfeOriginAndRejectsOtherOrigins() throws Exception {
        mockMvc.perform(
                        options("/api/courses")
                                .header(HttpHeaders.ORIGIN, "http://localhost:4202")
                                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                                .header(
                                        HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS,
                                        "authorization,content-type"))
                .andExpect(status().isOk())
                .andExpect(
                        header().string(
                                        HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN,
                                        "http://localhost:4202"));

        mockMvc.perform(
                        options("/api/courses")
                                .header(HttpHeaders.ORIGIN, "http://untrusted.example")
                                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                                .header(
                                        HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS,
                                        "authorization"))
                .andExpect(status().isForbidden());
    }

    @Test
    void validatesIssuerAndAudienceBeforeAuthenticatingRequests() throws Exception {
        mockMvc.perform(
                        get("/api/private")
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token(ISSUER, "another-api")))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(
                        get("/api/private")
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token("unexpected-issuer", AUDIENCE)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(
                        get("/api/private")
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token(ISSUER, AUDIENCE)))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsTokensWhenTheAccessApiReportsThatTheirSessionWasRevoked() throws Exception {
        when(sessionValidator.validate(any()))
                .thenReturn(
                        org.springframework.security.oauth2.core.OAuth2TokenValidatorResult.failure(
                                new org.springframework.security.oauth2.core.OAuth2Error(
                                        "invalid_token", "Inactive session", null)));

        mockMvc.perform(
                        get("/api/private")
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token(ISSUER, AUDIENCE)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void returnsServiceUnavailableWhenTheAccessApiCannotValidateTheSession() throws Exception {
        when(sessionValidator.validate(any()))
                .thenReturn(
                        org.springframework.security.oauth2.core.OAuth2TokenValidatorResult.failure(
                                new org.springframework.security.oauth2.core.OAuth2Error(
                                        AccessApiSessionJwtValidator
                                                .SESSION_VALIDATION_UNAVAILABLE_ERROR_CODE,
                                        "Unavailable",
                                        null)));

        mockMvc.perform(
                        get("/api/private")
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token(ISSUER, AUDIENCE)))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void restrictsActuatorMetricsToAdministrators() throws Exception {
        mockMvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
        mockMvc.perform(
                        get("/actuator/metrics")
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token(ISSUER, AUDIENCE)))
                .andExpect(status().isForbidden());
        mockMvc.perform(
                        get("/actuator/metrics")
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token(ISSUER, AUDIENCE, "SUPER_ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void rejectsJwtSecretsShorterThanThirtyTwoBytes() {
        assertThrows(
                IllegalStateException.class,
                () -> new SecurityConfiguration().jwtDecoder("too-short", ISSUER, AUDIENCE));
    }

    private static String token(String issuer, String audience) {
        return token(issuer, audience, "USER");
    }

    private static String token(String issuer, String audience, String role) {
        byte[] secretBytes = SECRET.getBytes(StandardCharsets.UTF_8);
        SecretKey key = new SecretKeySpec(secretBytes, "HmacSHA256");
        NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        Instant now = Instant.now();
        var claims =
                JwtClaimsSet.builder()
                        .issuer(issuer)
                        .subject("test-user")
                        .audience(java.util.List.of(audience))
                        .issuedAt(now)
                        .expiresAt(now.plusSeconds(300))
                        .claim("roles", java.util.List.of(role))
                        .claim("sid", "test-session")
                        .build();
        return encoder.encode(
                        JwtEncoderParameters.from(
                                JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
