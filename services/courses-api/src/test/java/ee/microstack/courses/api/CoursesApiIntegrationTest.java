package ee.microstack.courses.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import ee.microstack.courses.integration.access.AccessApiFeatureClient;
import ee.microstack.courses.persistence.CourseAccessRepository;
import ee.microstack.starter.web.security.AccessApiSessionJwtValidator;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CoursesApiIntegrationTest {
    private static final String SECRET = "test-only-jwt-signing-secret-at-least-32-bytes";
    private static final String SUBJECT = "test-user";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private CourseAccessRepository courseAccessRepository;
    @MockitoBean private AccessApiFeatureClient featureClient;
    @MockitoBean private AccessApiSessionJwtValidator sessionValidator;

    @BeforeEach
    void clearRights() {
        jdbc.update("DELETE FROM person_course_access");
        when(sessionValidator.validate(any(Jwt.class)))
                .thenReturn(OAuth2TokenValidatorResult.success());
    }

    @Test
    void requiresAuthenticationFeatureAndCurrentCourseRight() throws Exception {
        mockMvc.perform(get("/api/courses/COURSE-1")).andExpect(status().isUnauthorized());

        allowCoursesFeature(false);
        mockMvc.perform(
                        get("/api/courses/COURSE-1")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("USER")))
                .andExpect(status().isForbidden());

        allowCoursesFeature(true);
        mockMvc.perform(
                        get("/api/courses/COURSE-1")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("USER")))
                .andExpect(status().isForbidden());

        insertRight(SUBJECT, "COURSE-1", Instant.parse("2020-01-01T00:00:00Z"), null);
        mockMvc.perform(
                        get("/api/courses/COURSE-1")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courseId").value("COURSE-1"));
    }

    @Test
    void listsOnlyTheAuthenticatedUsersCurrentCoursesWhenFeatureIsAllowed() throws Exception {
        mockMvc.perform(get("/api/courses")).andExpect(status().isUnauthorized());

        allowCoursesFeature(false);
        mockMvc.perform(
                        get("/api/courses")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("USER")))
                .andExpect(status().isForbidden());

        allowCoursesFeature(true);
        Instant now = Instant.now();
        insertRight(SUBJECT, "COURSE-ACTIVE", now.minusSeconds(60), null);
        insertRight(SUBJECT, "COURSE-EXPIRED", now.minusSeconds(3600), now.minusSeconds(1800));
        insertRight(SUBJECT, "COURSE-FUTURE", now.plusSeconds(60), null);
        insertRight("another-user", "COURSE-OTHER", now.minusSeconds(60), null);

        mockMvc.perform(
                        get("/api/courses")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0]").value("COURSE-ACTIVE"));
    }

    @Test
    void administratorBypassesCourseAndFeatureChecksAndCanManageRights() throws Exception {
        String adminToken = token("SUPER_ADMIN");
        mockMvc.perform(
                        get("/api/courses/COURSE-UNKNOWN")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courseId").value("COURSE-UNKNOWN"));
        verifyNoInteractions(featureClient);

        String body =
                """
                {"courseId":"COURSE-2","validFrom":"2026-01-01T12:00:00","validUntil":null}
                """;
        mockMvc.perform(
                        post("/api/users/user-2/course-access")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.courseId").value("COURSE-2"))
                .andExpect(jsonPath("$.validFrom").value("2026-01-01T12:00:00"));

        OffsetDateTime stored =
                jdbc.queryForObject(
                        "SELECT valid_from FROM person_course_access WHERE person_id = ? AND course_id = ?",
                        OffsetDateTime.class,
                        "user-2",
                        "COURSE-2");
        assertEquals(Instant.parse("2026-01-01T10:00:00Z"), stored.toInstant());

        mockMvc.perform(
                        get("/api/users/user-2/course-access")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].courseId").value("COURSE-2"));

        Long accessId =
                jdbc.queryForObject(
                        "SELECT id FROM person_course_access WHERE person_id = ? AND course_id = ?",
                        Long.class,
                        "user-2",
                        "COURSE-2");
        mockMvc.perform(
                        put("/api/users/user-2/course-access/" + accessId)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                            {"courseId":"COURSE-3","validFrom":"2026-02-01T12:00:00","validUntil":null}
                            """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courseId").value("COURSE-3"));

        mockMvc.perform(
                        delete("/api/users/user-2/course-access/" + accessId)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isNoContent());
    }

    @Test
    void restrictsManagementToAdminsAndRejectsInvalidTallinnTimes() throws Exception {
        String userToken = token("USER");
        mockMvc.perform(
                        post("/api/users/user-2/course-access")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"courseId\":\"COURSE-2\",\"validFrom\":\"2026-01-01T12:00:00\"}"))
                .andExpect(status().isForbidden());

        String adminToken = token("SUPER_ADMIN");
        for (String invalidBody :
                List.of(
                        "{\"courseId\":\"COURSE-2\",\"validFrom\":\"2026-01-01T12:00:00\",\"validUntil\":\"2026-01-01T12:00:00\"}",
                        "{\"courseId\":\"COURSE-2\",\"validFrom\":\"2026-03-29T03:30:00\"}",
                        "{\"courseId\":\"COURSE-2\",\"validFrom\":\"2026-10-25T03:30:00\"}")) {
            mockMvc.perform(
                            post("/api/users/user-2/course-access")
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(invalidBody))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void validityEndIsExclusive() {
        Instant validUntil = Instant.parse("2026-01-01T10:00:00Z");
        insertRight(SUBJECT, "COURSE-1", Instant.parse("2026-01-01T09:00:00Z"), validUntil);

        assertTrue(
                courseAccessRepository.hasCurrentRight(
                        SUBJECT, "COURSE-1", validUntil.minusNanos(1)));
        assertFalse(courseAccessRepository.hasCurrentRight(SUBJECT, "COURSE-1", validUntil));
    }

    private void insertRight(
            String subject, String courseId, Instant validFrom, Instant validUntil) {
        jdbc.update(
                "INSERT INTO person_course_access (person_id, course_id, valid_from, valid_until) VALUES (?, ?, ?, ?)",
                subject,
                courseId,
                OffsetDateTime.ofInstant(validFrom, ZoneOffset.UTC),
                validUntil == null ? null : OffsetDateTime.ofInstant(validUntil, ZoneOffset.UTC));
    }

    private void allowCoursesFeature(boolean allowed) {
        when(featureClient.hasFeature(anyString(), eq("courses"))).thenReturn(allowed);
    }

    private static String token(String role) {
        SecretKey key = new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        Instant now = Instant.now();
        JwtClaimsSet claims =
                JwtClaimsSet.builder()
                        .issuer("microstack-access-api")
                        .subject(SUBJECT)
                        .audience(List.of("microstack-api"))
                        .issuedAt(now)
                        .expiresAt(now.plusSeconds(300))
                        .claim("roles", List.of(role))
                        .build();
        return encoder.encode(
                        JwtEncoderParameters.from(
                                org.springframework.security.oauth2.jwt.JwsHeader.with(
                                                MacAlgorithm.HS256)
                                        .build(),
                                claims))
                .getTokenValue();
    }
}
