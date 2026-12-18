package ee.microstack.courses.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ee.microstack.courses.integration.access.AccessApiFeatureClient;
import ee.microstack.courses.model.CourseAccess;
import ee.microstack.courses.persistence.CourseAccessRepository;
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
class CourseServiceTest {
    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    @Mock private CourseAccessRepository repository;
    @Mock private AccessApiFeatureClient featureClient;
    @Mock private Clock clock;
    @InjectMocks private CourseService service;

    @BeforeEach
    void setCurrentTime() {
        lenient().when(clock.instant()).thenReturn(NOW);
    }

    @Test
    void requiresCoursesFeatureAndCurrentCourseRight() {
        when(featureClient.hasFeature("test-token", "courses")).thenReturn(true);
        when(repository.hasCurrentRight("user-1", "COURSE-1", NOW)).thenReturn(true);

        service.requireCourseAccess(token("user-1", "USER"), " COURSE-1 ");

        verify(featureClient).hasFeature("test-token", "courses");
        verify(repository).hasCurrentRight("user-1", "COURSE-1", NOW);
    }

    @Test
    void deniesWhenFeatureOrCurrentCourseRightIsMissing() {
        when(featureClient.hasFeature("test-token", "courses")).thenReturn(false);
        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.requireCourseAccess(token("user-1", "USER"), "COURSE-1"));
        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());

        when(featureClient.hasFeature("test-token", "courses")).thenReturn(true);
        when(repository.hasCurrentRight("user-1", "COURSE-1", NOW)).thenReturn(false);
        exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.requireCourseAccess(token("user-1", "USER"), "COURSE-1"));
        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        verify(repository).hasCurrentRight("user-1", "COURSE-1", NOW);
    }

    @Test
    void superAdminBypassesFeatureAndCourseChecks() {
        service.requireCourseAccess(token("admin", "SUPER_ADMIN"), "COURSE-1");
        verifyNoInteractions(featureClient, repository);
    }

    @Test
    void listsOnlyAfterCheckingCoursesFeature() {
        when(featureClient.hasFeature("test-token", "courses")).thenReturn(true, false);
        when(repository.findCurrentCourseIds("user-1", NOW))
                .thenReturn(List.of("COURSE-1", "COURSE-2"));

        assertEquals(
                List.of("COURSE-1", "COURSE-2"), service.currentCourses(token("user-1", "USER")));
        verify(repository).findCurrentCourseIds("user-1", NOW);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.currentCourses(token("user-1", "USER")));
        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
    }

    @Test
    void convertsTallinnLocalTimeToUtcAndRejectsInvalidPeriodsAndDstTimes() {
        when(repository.create(any(CourseAccess.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CourseAccess access =
                service.grantAccess(
                        "user-1",
                        " COURSE-1 ",
                        LocalDateTime.parse("2026-01-01T12:00:00"),
                        LocalDateTime.parse("2026-01-02T12:00:00"));
        ArgumentCaptor<CourseAccess> captor = ArgumentCaptor.forClass(CourseAccess.class);
        verify(repository).create(captor.capture());

        assertEquals("COURSE-1", access.courseId());
        assertEquals(Instant.parse("2026-01-01T10:00:00Z"), access.validFrom());
        assertEquals(Instant.parse("2026-01-02T10:00:00Z"), access.validUntil());
        assertEquals(access, captor.getValue());

        assertBadRequest(
                () ->
                        service.grantAccess(
                                "user-1",
                                "COURSE-1",
                                LocalDateTime.parse("2026-01-01T12:00:00"),
                                LocalDateTime.parse("2026-01-01T12:00:00")));
        assertBadRequest(
                () ->
                        service.grantAccess(
                                "user-1",
                                "COURSE-1",
                                LocalDateTime.parse("2026-03-29T03:30:00"),
                                null));
        assertBadRequest(
                () ->
                        service.grantAccess(
                                "user-1",
                                "COURSE-1",
                                LocalDateTime.parse("2026-10-25T03:30:00"),
                                null));
        assertBadRequest(() -> service.grantAccess(" ", "COURSE-1", LocalDateTime.now(), null));
    }

    @Test
    void updateAndRevokeAreScopedToPersonAndReportMissingRights() {
        when(repository.update(any(CourseAccess.class)))
                .thenReturn(Optional.of(new CourseAccess(8, "user-1", "COURSE-2", NOW, null)))
                .thenReturn(Optional.empty());
        when(repository.delete("user-1", 99)).thenReturn(false);

        CourseAccess updated =
                service.updateAccess(
                        "user-1", 8, "COURSE-2", LocalDateTime.parse("2026-01-01T12:00:00"), null);
        assertEquals("COURSE-2", updated.courseId());
        ArgumentCaptor<CourseAccess> captor = ArgumentCaptor.forClass(CourseAccess.class);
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
                                        "COURSE-2",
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
