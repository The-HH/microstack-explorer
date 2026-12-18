package ee.microstack.electricity.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import ee.microstack.electricity.persistence.EicAccessRepository;
import ee.microstack.starter.web.security.AccessApiSessionJwtValidator;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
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
class ElectricityApiIntegrationTest {
    private static final String SECRET = "test-only-jwt-signing-secret-at-least-32-bytes";
    private static final String SUBJECT = "test-user";
    private static final String CONSUMPTION_EIC = "EIC-CONSUMPTION";
    private static final Instant VALID_FROM = Instant.parse("2020-01-01T00:00:00Z");

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EicAccessRepository eicAccessRepository;
    @MockitoBean private AccessApiSessionJwtValidator sessionValidator;

    @BeforeEach
    void clearRights() {
        jdbc.update("DELETE FROM person_eic_access");
        jdbc.update("DELETE FROM consumption WHERE eic = ?", CONSUMPTION_EIC);
        jdbc.update("DELETE FROM measurement_point WHERE eic = ?", CONSUMPTION_EIC);
        when(sessionValidator.validate(any(Jwt.class)))
                .thenReturn(OAuth2TokenValidatorResult.success());
    }

    @Test
    void returnsThreeDecimalValuesAndAggregatesRoundedDaysForAuthorizedEic() throws Exception {
        jdbc.update(
                "INSERT INTO measurement_point (eic, name, location) VALUES (?, ?, ?)",
                CONSUMPTION_EIC,
                "Integration test point",
                "Test location");
        YearMonth month = YearMonth.now(ZoneId.of("Europe/Tallinn")).minusMonths(1);
        LocalDate firstDay = month.atDay(1);
        LocalDate secondDay = month.atDay(2);
        insertConsumption(firstDay, 0.0054, 0.0054);
        insertConsumption(secondDay, 0.0066, 0.0066);
        insertRight(SUBJECT, CONSUMPTION_EIC, VALID_FROM, null);

        mockMvc.perform(
                        get("/api/electricity/consumption")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("USER"))
                                .param("eic", CONSUMPTION_EIC)
                                .param("start", firstDay.toString())
                                .param("end", secondDay.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.measurementPoint.eic").value(CONSUMPTION_EIC))
                .andExpect(jsonPath("$.startDate").value(firstDay.toString()))
                .andExpect(
                        jsonPath("$.consumptionByYears['" + month.getYear() + "'].consumptionSum")
                                .value(0.012))
                .andExpect(
                        jsonPath(
                                        "$.consumptionByYears['"
                                                + month.getYear()
                                                + "'].consumptionByMonths['"
                                                + month
                                                + "'].consumptionSum")
                                .value(0.012))
                .andExpect(
                        jsonPath(
                                        "$.consumptionByYears['"
                                                + month.getYear()
                                                + "'].consumptionByMonths['"
                                                + month
                                                + "'].consumptionByDays['"
                                                + firstDay
                                                + "'].consumptionSum")
                                .value(0.005))
                .andExpect(
                        jsonPath(
                                        "$.consumptionByYears['"
                                                + month.getYear()
                                                + "'].consumptionByMonths['"
                                                + month
                                                + "'].consumptionByDays['"
                                                + secondDay
                                                + "'].consumptionSum")
                                .value(0.007))
                .andExpect(
                        jsonPath(
                                        "$.consumptionByYears['"
                                                + month.getYear()
                                                + "'].consumptionByMonths['"
                                                + month
                                                + "'].consumptionByDays['"
                                                + firstDay
                                                + "'].hourConsumptionIntervals['01']")
                                .value(0.005))
                .andExpect(
                        jsonPath(
                                        "$.consumptionByYears['"
                                                + month.getYear()
                                                + "'].consumptionByMonths['"
                                                + month
                                                + "'].consumptionByDays['"
                                                + secondDay
                                                + "'].hourConsumptionIntervals['01']")
                                .value(0.007));
    }

    @Test
    void rejectsConsumptionRangeStartingBeforeJanuaryFirst() throws Exception {
        jdbc.update(
                "INSERT INTO measurement_point (eic, name, location) VALUES (?, ?, ?)",
                CONSUMPTION_EIC,
                "Integration test point",
                "Test location");
        LocalDate earliest =
                LocalDate.now(ZoneId.of("Europe/Tallinn")).minusYears(2).withDayOfYear(1);
        LocalDate end = earliest.plusDays(1);
        insertRight(SUBJECT, CONSUMPTION_EIC, VALID_FROM, null);

        mockMvc.perform(
                        get("/api/electricity/consumption")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("USER"))
                                .param("eic", CONSUMPTION_EIC)
                                .param("start", earliest.minusDays(2).toString())
                                .param("end", end.toString()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void consumptionRequiresAuthenticationAndCurrentEicRight() throws Exception {
        mockMvc.perform(
                        get("/api/electricity/consumption")
                                .param("eic", CONSUMPTION_EIC)
                                .param(
                                        "start",
                                        LocalDate.now(ZoneId.of("Europe/Tallinn"))
                                                .minusDays(1)
                                                .toString())
                                .param(
                                        "end",
                                        LocalDate.now(ZoneId.of("Europe/Tallinn")).toString()))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(
                        get("/api/electricity/consumption")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("USER"))
                                .param("eic", CONSUMPTION_EIC)
                                .param(
                                        "start",
                                        LocalDate.now(ZoneId.of("Europe/Tallinn"))
                                                .minusDays(1)
                                                .toString())
                                .param(
                                        "end",
                                        LocalDate.now(ZoneId.of("Europe/Tallinn")).toString()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void malformedConsumptionDateReturnsProblemDetails() throws Exception {
        insertRight(SUBJECT, CONSUMPTION_EIC, VALID_FROM, null);

        mockMvc.perform(
                        get("/api/electricity/consumption")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("USER"))
                                .param("eic", CONSUMPTION_EIC)
                                .param("start", "not-a-date")
                                .param(
                                        "end",
                                        LocalDate.now(ZoneId.of("Europe/Tallinn")).toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.instance").exists());
    }

    private void insertConsumption(LocalDate date, double h01, double total) {
        String hourColumns =
                IntStream.rangeClosed(1, 24)
                        .mapToObj(hour -> "h%02d".formatted(hour))
                        .collect(Collectors.joining(", "));
        String hourPlaceholders =
                IntStream.range(0, 24).mapToObj(ignored -> "?").collect(Collectors.joining(", "));
        String sql =
                "INSERT INTO consumption (consumption_date, eic, "
                        + hourColumns
                        + ", total) VALUES (?, ?, "
                        + hourPlaceholders
                        + ", ? )";
        Object[] values = new Object[27];
        values[0] = date;
        values[1] = CONSUMPTION_EIC;
        values[2] = h01;
        for (int index = 3; index < 26; index++) {
            values[index] = 0.0;
        }
        values[26] = total;
        jdbc.update(sql, values);
    }

    @Test
    void requiresAuthenticationAndCurrentEicRight() throws Exception {
        mockMvc.perform(get("/api/electricity/EIC-1")).andExpect(status().isUnauthorized());

        mockMvc.perform(
                        get("/api/electricity/EIC-1")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("USER")))
                .andExpect(status().isForbidden());

        insertRight(SUBJECT, "EIC-1", VALID_FROM, null);
        mockMvc.perform(
                        get("/api/electricity/EIC-1")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eic").value("EIC-1"));
    }

    @Test
    void listsOnlyTheAuthenticatedUsersCurrentEicsWithoutSeparateFeatureGrant() throws Exception {
        mockMvc.perform(get("/api/electricity")).andExpect(status().isUnauthorized());

        Instant now = Instant.now();
        insertRight(SUBJECT, "EIC-ACTIVE", now.minusSeconds(60), null);
        insertRight(SUBJECT, "EIC-DEMO-002", now.minusSeconds(60), null);
        insertRight(SUBJECT, "EIC-DEMO-003", now.minusSeconds(60), null);
        insertRight(SUBJECT, "EIC-EXPIRED", now.minusSeconds(3600), now.minusSeconds(1800));
        insertRight("another-user", "EIC-OTHER", now.minusSeconds(60), null);

        mockMvc.perform(
                        get("/api/electricity")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0]").value("EIC-ACTIVE"))
                .andExpect(jsonPath("$[1]").value("EIC-DEMO-002"))
                .andExpect(jsonPath("$[2]").value("EIC-DEMO-003"))
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void administratorCanReadAnyEicAndManageRights() throws Exception {
        mockMvc.perform(
                        get("/api/electricity/EIC-UNKNOWN")
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + token("SUPER_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eic").value("EIC-UNKNOWN"));

        String adminToken = token("SUPER_ADMIN");
        String body =
                """
            {"eic":"EIC-2","validFrom":"2026-01-01T12:00:00","validUntil":null}
            """;
        mockMvc.perform(
                        post("/api/users/user-2/eic-access")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.eic").value("EIC-2"))
                .andExpect(jsonPath("$.validFrom").value("2026-01-01T12:00:00"));

        OffsetDateTime stored =
                jdbc.queryForObject(
                        "SELECT valid_from FROM person_eic_access WHERE person_id = ? AND eic = ?",
                        OffsetDateTime.class,
                        "user-2",
                        "EIC-2");
        org.junit.jupiter.api.Assertions.assertEquals(
                Instant.parse("2026-01-01T10:00:00Z"), stored.toInstant());

        mockMvc.perform(
                        get("/api/users/user-2/eic-access")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].eic").value("EIC-2"));
        Long accessId =
                jdbc.queryForObject(
                        "SELECT id FROM person_eic_access WHERE person_id = ? AND eic = ?",
                        Long.class,
                        "user-2",
                        "EIC-2");
        mockMvc.perform(
                        put("/api/users/user-2/eic-access/" + accessId)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"eic":"EIC-3","validFrom":"2026-02-01T12:00:00","validUntil":null}
                                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eic").value("EIC-3"));
        mockMvc.perform(
                        delete("/api/users/user-2/eic-access/" + accessId)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isNoContent());
    }

    @Test
    void onlyAdministratorsCanManageEicRightsAndValidityMustBeValid() throws Exception {
        String userToken = token("USER");
        mockMvc.perform(
                        post("/api/users/user-2/eic-access")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"eic\":\"EIC-2\",\"validFrom\":\"2026-01-01T12:00:00\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(
                        post("/api/users/user-2/eic-access")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("SUPER_ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"eic\":\"EIC-2\",\"validFrom\":\"2026-01-01T12:00:00\",\"validUntil\":\"2026-01-01T12:00:00\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(
                        post("/api/users/user-2/eic-access")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("SUPER_ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"eic\":\"EIC-2\",\"validFrom\":\"2026-03-29T03:30:00\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        post("/api/users/user-2/eic-access")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token("SUPER_ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"eic\":\"EIC-2\",\"validFrom\":\"2026-10-25T03:30:00\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void validityEndIsExclusive() {
        Instant validUntil = Instant.parse("2026-01-01T10:00:00Z");
        insertRight(SUBJECT, "EIC-1", VALID_FROM, validUntil);

        org.junit.jupiter.api.Assertions.assertTrue(
                eicAccessRepository.hasCurrentRight(SUBJECT, "EIC-1", validUntil.minusSeconds(1)));
        org.junit.jupiter.api.Assertions.assertFalse(
                eicAccessRepository.hasCurrentRight(SUBJECT, "EIC-1", validUntil));
    }

    private void insertRight(String subject, String eic, Instant validFrom, Instant validUntil) {
        jdbc.update(
                "INSERT INTO person_eic_access (person_id, eic, valid_from, valid_until) VALUES (?, ?, ?, ?)",
                subject,
                eic,
                OffsetDateTime.ofInstant(validFrom, ZoneOffset.UTC),
                validUntil == null ? null : OffsetDateTime.ofInstant(validUntil, ZoneOffset.UTC));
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
