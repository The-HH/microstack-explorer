package ee.microstack.access.api;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ee.microstack.access.model.UserRole;
import ee.microstack.access.persistence.entity.AccessUserEntity;
import ee.microstack.access.persistence.entity.RefreshTokenEntity;
import ee.microstack.access.persistence.repository.AccessUserJpaRepository;
import ee.microstack.access.persistence.repository.FeatureFlagJpaRepository;
import ee.microstack.access.persistence.repository.LoginAttemptJpaRepository;
import ee.microstack.access.persistence.repository.RefreshTokenJpaRepository;
import ee.microstack.access.security.RefreshTokenService;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(
        properties = {
            "security.login-rate-limit.max-attempts=2",
            "security.login-rate-limit.max-ip-attempts=4",
            "security.refresh-cookie-secure=false",
            "security.refresh-token.expires-in-seconds=60"
        })
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AccessApiIntegrationTest {
    private static final String FIRST_CLIENT = "198.51.100.21";
    private static final String SECOND_CLIENT = "198.51.100.22";
    private static final String RATE_LIMIT_CLIENT = "198.51.100.23";

    @Autowired private MockMvc mockMvc;

    @Autowired private ObjectMapper objectMapper;

    @Autowired private JwtEncoder jwtEncoder;

    @Autowired private AccessUserJpaRepository users;

    @Autowired private FeatureFlagJpaRepository featureFlags;

    @Autowired private LoginAttemptJpaRepository loginAttempts;

    @Autowired private RefreshTokenJpaRepository refreshTokens;

    @Autowired private RefreshTokenService refreshTokenService;

    @BeforeEach
    void clearLoginAttempts() {
        loginAttempts.deleteAll();
        refreshTokens.deleteAll();
        setAllFeatureFlags(true);
    }

    @AfterEach
    void removeFeatureAdministrationFixtures() {
        refreshTokens.deleteBySubjectIn(List.of("test-admin", "test-target"));
        users.deleteAllById(List.of("test-admin", "test-target"));
        setAllFeatureFlags(true);
    }

    @Test
    void authenticatesAgainstDatabaseAndReturnsGloballyEnabledFeatures() throws Exception {
        mockMvc.perform(get("/api/users/me")).andExpect(status().isUnauthorized());

        AuthController.TokenResponse token = login("demo1", "demo-password", FIRST_CLIENT);

        mockMvc.perform(
                        get("/api/users/me")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value("test-user-1"));
        mockMvc.perform(
                        get("/api/users/me/features")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token.accessToken()))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$")
                                .value(containsInAnyOrder("electricity", "courses", "garfield")));
    }

    @Test
    void superAdminManagesGlobalFeatureFlagsAndDisabledFlagsApplyToEveryUser() throws Exception {
        saveAdminAndTargetUsers();
        String adminToken =
                signedTokenWithSubjectAndRoles(
                        "test-admin",
                        "microstack-access-api",
                        List.of("microstack-api"),
                        List.of("SUPER_ADMIN"));
        String userToken =
                signedTokenWithSubjectAndRoles(
                        "test-target",
                        "microstack-access-api",
                        List.of("microstack-api"),
                        List.of("USER"));

        mockMvc.perform(
                        get("/api/features")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(
                        put("/api/features/courses")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":false}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(
                        get("/api/features")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].featureKey").value("courses"))
                .andExpect(jsonPath("$[0].enabled").value(true))
                .andExpect(jsonPath("$[1].featureKey").value("electricity"))
                .andExpect(jsonPath("$[2].featureKey").value("garfield"));

        for (String featureKey : List.of("electricity", "courses", "garfield")) {
            mockMvc.perform(
                            put("/api/features/" + featureKey)
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"enabled\":false}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.featureKey").value(featureKey))
                    .andExpect(jsonPath("$.enabled").value(false));
        }

        for (String token : List.of(adminToken, userToken)) {
            mockMvc.perform(
                            get("/api/users/me/features")
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").isEmpty());
        }

        mockMvc.perform(
                        put("/api/features/unknown")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":false}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        put("/api/features/courses")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":null}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void loginRefreshReplayAndLogoutFollowSingleUseRefreshTokenFlow() throws Exception {
        MvcResult loginResult = performLogin("demo1", "demo-password", FIRST_CLIENT);
        AuthController.TokenResponse initialToken = readToken(loginResult);
        assertNotNull(initialToken.accessToken());
        mockMvc.perform(
                        post("/api/auth/validate-session")
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + initialToken.accessToken()))
                .andExpect(status().isNoContent());
        Cookie initialCookie = refreshCookie(loginResult);
        assertNotNull(initialCookie);
        String initialCookieHeader = loginResult.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertNotNull(initialCookieHeader);
        assertTrue(initialCookieHeader.contains("HttpOnly"));
        assertTrue(initialCookieHeader.contains("SameSite=Strict"));
        assertTrue(initialCookieHeader.contains("Path=/api/auth"));
        assertTrue(initialCookieHeader.contains("Max-Age=60"));

        String storedHash = refreshTokens.findBySubject("test-user-1").orElseThrow().getTokenHash();
        assertNotEquals(initialCookie.getValue(), storedHash);

        mockMvc.perform(post("/api/auth/refresh").cookie(initialCookie))
                .andExpect(status().isBadRequest());

        MvcResult refreshResult =
                mockMvc.perform(
                                post("/api/auth/refresh")
                                        .header("X-Refresh-Request", "1")
                                        .cookie(initialCookie))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.tokenType").value("Bearer"))
                        .andReturn();
        AuthController.TokenResponse refreshedToken = readToken(refreshResult);
        Cookie rotatedCookie = refreshCookie(refreshResult);
        assertNotNull(rotatedCookie);
        assertNotEquals(initialCookie.getValue(), rotatedCookie.getValue());
        mockMvc.perform(
                        get("/api/users/me")
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + refreshedToken.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value("test-user-1"));

        mockMvc.perform(
                        post("/api/auth/refresh")
                                .header("X-Refresh-Request", "1")
                                .cookie(initialCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

        mockMvc.perform(
                        post("/api/auth/logout")
                                .header("X-Refresh-Request", "1")
                                .cookie(rotatedCookie))
                .andExpect(status().isNoContent())
                .andExpect(
                        header().string(
                                        HttpHeaders.SET_COOKIE,
                                        org.hamcrest.Matchers.containsString("Max-Age=0")));
        assertEquals(0, refreshTokens.count());
        mockMvc.perform(
                        get("/api/users/me")
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + refreshedToken.accessToken()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(
                        post("/api/auth/refresh")
                                .header("X-Refresh-Request", "1")
                                .cookie(rotatedCookie))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refreshRejectsExpiredTokenWithoutChangingTheCookie() throws Exception {
        MvcResult loginResult = performLogin("demo1", "demo-password", FIRST_CLIENT);
        Cookie refreshCookie = refreshCookie(loginResult);
        assertNotNull(refreshCookie);
        RefreshTokenEntity token = refreshTokens.findBySubject("test-user-1").orElseThrow();
        token.setExpiresAt(Instant.now().minusSeconds(1));
        refreshTokens.save(token);

        mockMvc.perform(
                        post("/api/auth/refresh")
                                .header("X-Refresh-Request", "1")
                                .cookie(refreshCookie))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    @Test
    void adminUserDirectoryDoesNotExposeMfeVisibilityData() throws Exception {
        saveAdminAndTargetUsers();
        String adminToken =
                signedTokenWithSubjectAndRoles(
                        "test-admin",
                        "microstack-access-api",
                        List.of("microstack-api"),
                        List.of("SUPER_ADMIN"));
        mockMvc.perform(
                        get("/api/admin/users")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].username").exists())
                .andExpect(jsonPath("$[0].activeFeatures").doesNotExist());
    }

    @Test
    void rateLimitsUsernameAcrossAddressesAndAggregatesAttemptsPerAddress() throws Exception {
        assertEquals(
                401, failedLogin("rate-limit-user", RATE_LIMIT_CLIENT).getResponse().getStatus());
        assertEquals(
                401, failedLogin("rate-limit-user", RATE_LIMIT_CLIENT).getResponse().getStatus());
        assertEquals(
                429, failedLogin("rate-limit-user", RATE_LIMIT_CLIENT).getResponse().getStatus());
        assertEquals(429, failedLogin("rate-limit-user", SECOND_CLIENT).getResponse().getStatus());
        assertEquals(401, failedLogin("another-user", RATE_LIMIT_CLIENT).getResponse().getStatus());
        assertEquals(401, failedLogin("third-user", RATE_LIMIT_CLIENT).getResponse().getStatus());
        assertEquals(429, failedLogin("fourth-user", RATE_LIMIT_CLIENT).getResponse().getStatus());
    }

    @Test
    void treatsUsernamesAsCaseSensitiveForAuthenticationAndRateLimiting() throws Exception {
        assertEquals(401, failedLogin("demo1", FIRST_CLIENT).getResponse().getStatus());
        assertEquals(401, failedLogin("demo1", FIRST_CLIENT).getResponse().getStatus());

        // The correct password for demo1 must not authenticate with a differently cased username.
        mockMvc.perform(
                        post("/api/auth/token")
                                .header("X-Forwarded-For", FIRST_CLIENT)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                new AuthController.LoginRequest(
                                                        "DEMO1", "demo-password"))))
                .andExpect(status().isUnauthorized());

        // A differently cased name has its own rate-limit bucket.
        assertEquals(401, failedLogin("DEMO1", FIRST_CLIENT).getResponse().getStatus());
        assertEquals(429, failedLogin("demo1", SECOND_CLIENT).getResponse().getStatus());
    }

    @Test
    void rejectsMalformedOrOverlongUsernamesBeforeRecordingAnAttempt() throws Exception {
        mockMvc.perform(
                        post("/api/auth/token")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"username\":\"bad name\",\"password\":\"wrong\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        post("/api/auth/token")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                new AuthController.LoginRequest(
                                                        "a".repeat(65), "wrong"))))
                .andExpect(status().isBadRequest());
        assertEquals(0, loginAttempts.count());
    }

    @Test
    void appliesConfiguredCorsPolicy() throws Exception {
        mockMvc.perform(
                        options("/api/users/me")
                                .header(HttpHeaders.ORIGIN, "http://ui.test")
                                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isOk())
                .andExpect(
                        header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://ui.test"));

        mockMvc.perform(
                        options("/api/admin/users")
                                .header(HttpHeaders.ORIGIN, "http://localhost:4201")
                                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                                .header(
                                        HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS,
                                        "X-Refresh-Request"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"))
                .andExpect(
                        header().string(
                                        HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS,
                                        org.hamcrest.Matchers.containsString("X-Refresh-Request")))
                .andExpect(
                        header().string(
                                        HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN,
                                        "http://localhost:4201"));

        mockMvc.perform(
                        options("/api/admin/users")
                                .header(HttpHeaders.ORIGIN, "http://untrusted.example")
                                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden());
    }

    @Test
    void doesNotExposeH2ConsoleOutsideLocalProfile() throws Exception {
        mockMvc.perform(get("/h2-console/")).andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsSignedTokensWithUnexpectedIssuerOrAudience() throws Exception {
        assertInvalidTokenRejected(signedToken("unexpected-issuer", List.of("microstack-api")));
        assertInvalidTokenRejected(signedToken("microstack-access-api", List.of("another-api")));
    }

    @Test
    void restrictsActuatorMetricsToAdministrators() throws Exception {
        mockMvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
        mockMvc.perform(
                        get("/actuator/metrics")
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer "
                                                + signedTokenWithRoles(
                                                        "microstack-access-api",
                                                        List.of("microstack-api"),
                                                        List.of("USER"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(
                        get("/actuator/metrics")
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer "
                                                + signedTokenWithRoles(
                                                        "microstack-access-api",
                                                        List.of("microstack-api"),
                                                        List.of("SUPER_ADMIN"))))
                .andExpect(status().isOk());
    }

    @Test
    void rejectsExpiredSignedTokens() throws Exception {
        Instant expiredAt = Instant.now().minusSeconds(600);
        JwtClaimsSet claims =
                JwtClaimsSet.builder()
                        .issuer("microstack-access-api")
                        .subject("test-user-1")
                        .audience(List.of("microstack-api"))
                        .issuedAt(expiredAt.minusSeconds(300))
                        .expiresAt(expiredAt)
                        .claim("roles", List.of("USER"))
                        .build();
        String expiredToken =
                jwtEncoder
                        .encode(
                                JwtEncoderParameters.from(
                                        JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                        .getTokenValue();

        assertInvalidTokenRejected(expiredToken);
    }

    private String signedToken(String issuer, List<String> audience) {
        return signedTokenWithRoles(issuer, audience, List.of("USER"));
    }

    private void saveAdminAndTargetUsers() {
        String passwordHash = "$2a$10$zXxfeX4ecV.2R9FslxdWBe.OHySabJI9tAmF5PIjeISsV1w70nFe.";
        users.saveAll(
                List.of(
                        new AccessUserEntity(
                                "test-admin", "test-admin", passwordHash, UserRole.SUPER_ADMIN),
                        new AccessUserEntity(
                                "test-target", "test-target", passwordHash, UserRole.USER)));
    }

    private void setAllFeatureFlags(boolean enabled) {
        var flags = featureFlags.findAllByOrderByFeatureKeyAsc();
        flags.forEach(flag -> flag.setEnabled(enabled));
        featureFlags.saveAll(flags);
    }

    private String signedTokenWithRoles(String issuer, List<String> audience, List<String> roles) {
        return signedTokenWithSubjectAndRoles("test-user-1", issuer, audience, roles);
    }

    private String signedTokenWithSubjectAndRoles(
            String subject, String issuer, List<String> audience, List<String> roles) {
        String sessionId = refreshTokenService.issue(subject).sessionId();
        Instant now = Instant.now();
        JwtClaimsSet claims =
                JwtClaimsSet.builder()
                        .issuer(issuer)
                        .subject(subject)
                        .audience(audience)
                        .issuedAt(now)
                        .expiresAt(now.plusSeconds(300))
                        .claim("roles", roles)
                        .claim("sid", sessionId)
                        .build();
        return jwtEncoder
                .encode(
                        JwtEncoderParameters.from(
                                JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    private void assertInvalidTokenRejected(String token) throws Exception {
        mockMvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    private AuthController.TokenResponse login(
            String username, String password, String clientAddress) throws Exception {
        AuthController.TokenResponse token =
                readToken(performLogin(username, password, clientAddress));
        assertNotNull(token.accessToken());
        return token;
    }

    private MvcResult performLogin(String username, String password, String clientAddress)
            throws Exception {
        return mockMvc.perform(
                        post("/api/auth/token")
                                .header("X-Forwarded-For", clientAddress)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                new AuthController.LoginRequest(
                                                        username, password))))
                .andExpect(status().isOk())
                .andReturn();
    }

    private AuthController.TokenResponse readToken(MvcResult result) throws Exception {
        return objectMapper.readValue(
                result.getResponse().getContentAsString(), AuthController.TokenResponse.class);
    }

    private Cookie refreshCookie(MvcResult result) {
        String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertNotNull(setCookie);
        String value = setCookie.substring("refresh_token=".length()).split(";", 2)[0];
        return new Cookie("refresh_token", value);
    }

    private MvcResult failedLogin(String username, String clientAddress) throws Exception {
        return mockMvc.perform(
                        post("/api/auth/token")
                                .header("X-Forwarded-For", clientAddress)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                new AuthController.LoginRequest(
                                                        username, "wrong"))))
                .andReturn();
    }
}
