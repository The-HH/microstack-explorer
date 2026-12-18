package ee.microstack.electricity.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ee.microstack.electricity.model.EicAccess;
import ee.microstack.electricity.persistence.EicAccessRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class ElectricityServiceTest {
    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    @Mock private EicAccessRepository repository;
    @Mock private Clock clock;
    @InjectMocks private ElectricityService service;

    @BeforeEach
    void setCurrentTime() {
        lenient().when(clock.instant()).thenReturn(NOW);
    }

    @Test
    void requiresCurrentEicRight() {
        when(repository.hasCurrentRight("user-1", "EIC-1", NOW)).thenReturn(true);

        service.requireEicAccess(token("user-1", "USER"), "EIC-1");

        verify(repository).hasCurrentRight("user-1", "EIC-1", NOW);
    }

    @Test
    void deniesWhenCurrentEicRightIsMissing() {
        when(repository.hasCurrentRight("user-1", "EIC-1", NOW)).thenReturn(false);
        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.requireEicAccess(token("user-1", "USER"), "EIC-1"));
        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        verify(repository).hasCurrentRight("user-1", "EIC-1", NOW);
    }

    @Test
    void superAdminBypassesEicChecks() {
        service.requireEicAccess(token("admin", "SUPER_ADMIN"), "EIC-1");

        verifyNoInteractions(repository);
    }

    @Test
    void listsCurrentEicsForAuthenticatedUser() {
        when(repository.findCurrentEics("user-1", NOW)).thenReturn(List.of("EIC-1", "EIC-2"));

        assertEquals(List.of("EIC-1", "EIC-2"), service.currentEics(token("user-1", "USER")));

        verify(repository).findCurrentEics("user-1", NOW);
    }

    @Test
    void convertsTallinnLocalTimeToUtcAndRejectsInvalidPeriodsAndDstTimes() {
        when(repository.create(any(EicAccess.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EicAccess access =
                service.grantAccess(
                        "user-1",
                        "EIC-1",
                        LocalDateTime.parse("2026-01-01T12:00:00"),
                        LocalDateTime.parse("2026-01-02T12:00:00"));
        ArgumentCaptor<EicAccess> captor = ArgumentCaptor.forClass(EicAccess.class);
        verify(repository).create(captor.capture());

        assertEquals(Instant.parse("2026-01-01T10:00:00Z"), access.validFrom());
        assertEquals(Instant.parse("2026-01-02T10:00:00Z"), access.validUntil());
        assertEquals(access, captor.getValue());

        assertBadRequest(
                () ->
                        service.grantAccess(
                                "user-1",
                                "EIC-1",
                                LocalDateTime.parse("2026-01-01T12:00:00"),
                                LocalDateTime.parse("2026-01-01T12:00:00")));
        for (String invalidTime : List.of("2026-03-29T03:30:00", "2026-10-25T03:30:00")) {
            assertBadRequest(
                    () ->
                            service.grantAccess(
                                    "user-1", "EIC-1", LocalDateTime.parse(invalidTime), null));
        }
        assertBadRequest(
                () ->
                        service.grantAccess(
                                " ", "EIC-1", LocalDateTime.parse("2026-01-01T12:00:00"), null));
        assertBadRequest(
                () ->
                        service.grantAccess(
                                "user-1", " ", LocalDateTime.parse("2026-01-01T12:00:00"), null));
    }

    @Test
    void updateAndRevokeAreScopedToPersonAndReportMissingRights() {
        when(repository.update(any(EicAccess.class)))
                .thenReturn(Optional.of(new EicAccess(8, "user-1", "EIC-2", NOW, null)))
                .thenReturn(Optional.empty());
        when(repository.delete("user-1", 99)).thenReturn(false);

        EicAccess updated =
                service.updateAccess(
                        "user-1", 8, "EIC-2", LocalDateTime.parse("2026-01-01T12:00:00"), null);
        assertEquals("EIC-2", updated.eic());
        ArgumentCaptor<EicAccess> captor = ArgumentCaptor.forClass(EicAccess.class);
        verify(repository).update(captor.capture());
        assertEquals(8, captor.getValue().id());
        assertEquals("user-1", captor.getValue().personId());

        ResponseStatusException notFound =
                assertThrows(
                        ResponseStatusException.class,
                        () ->
                                service.updateAccess(
                                        "user-1",
                                        99,
                                        "EIC-2",
                                        LocalDateTime.parse("2026-01-01T12:00:00"),
                                        null));
        assertEquals(HttpStatus.NOT_FOUND, notFound.getStatusCode());

        notFound =
                assertThrows(
                        ResponseStatusException.class, () -> service.revokeAccess("user-1", 99));
        assertEquals(HttpStatus.NOT_FOUND, notFound.getStatusCode());
        verify(repository).delete("user-1", 99);
    }

    private static void assertBadRequest(Runnable action) {
        ResponseStatusException exception =
                assertThrows(ResponseStatusException.class, action::run);
        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
    }

    private static Jwt token(String subject, String role) {
        return Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .subject(subject)
                .claim("roles", List.of(role))
                .build();
    }
}
