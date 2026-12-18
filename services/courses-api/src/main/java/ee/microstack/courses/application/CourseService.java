package ee.microstack.courses.application;

import ee.microstack.courses.constants.CoursesConstants;
import ee.microstack.courses.integration.access.AccessApiFeatureClient;
import ee.microstack.courses.model.CourseAccess;
import ee.microstack.courses.persistence.CourseAccessRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.zone.ZoneRules;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class CourseService {
    private final CourseAccessRepository courseAccessRepository;
    private final AccessApiFeatureClient accessApiFeatureClient;
    private final Clock clock;

    public CourseService(
            CourseAccessRepository courseAccessRepository,
            AccessApiFeatureClient accessApiFeatureClient,
            Clock clock) {
        this.courseAccessRepository = courseAccessRepository;
        this.accessApiFeatureClient = accessApiFeatureClient;
        this.clock = clock;
    }

    public List<String> currentCourses(Jwt jwt) {
        if (!accessApiFeatureClient.hasFeature(
                jwt.getTokenValue(), CoursesConstants.COURSES_FEATURE)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Courses feature access denied");
        }
        return courseAccessRepository.findCurrentCourseIds(jwt.getSubject(), clock.instant());
    }

    public void requireCourseAccess(Jwt jwt, String courseId) {
        String normalizedCourseId = validateCourseId(courseId);
        if (isSuperAdmin(jwt)) {
            return;
        }
        if (!accessApiFeatureClient.hasFeature(
                        jwt.getTokenValue(), CoursesConstants.COURSES_FEATURE)
                || !courseAccessRepository.hasCurrentRight(
                        jwt.getSubject(), normalizedCourseId, clock.instant())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Course access denied");
        }
    }

    public void requireSuperAdmin(Jwt jwt) {
        if (!isSuperAdmin(jwt)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Only super admins can manage course access");
        }
    }

    public List<CourseAccess> accessesFor(String personId) {
        validatePersonId(personId);
        return courseAccessRepository.findByPerson(personId);
    }

    @Transactional
    public CourseAccess grantAccess(
            String personId, String courseId, LocalDateTime validFrom, LocalDateTime validUntil) {
        return courseAccessRepository.create(
                createAccess(0, personId, courseId, validFrom, validUntil));
    }

    @Transactional
    public CourseAccess updateAccess(
            String personId,
            long id,
            String courseId,
            LocalDateTime validFrom,
            LocalDateTime validUntil) {
        CourseAccess access = createAccess(id, personId, courseId, validFrom, validUntil);
        return courseAccessRepository
                .update(access)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Course access not found"));
    }

    @Transactional
    public void revokeAccess(String personId, long id) {
        validatePersonId(personId);
        if (!courseAccessRepository.delete(personId, id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Course access not found");
        }
    }

    private CourseAccess createAccess(
            long id,
            String personId,
            String courseId,
            LocalDateTime validFrom,
            LocalDateTime validUntil) {
        validatePersonId(personId);
        String normalizedCourseId = validateCourseId(courseId);
        Instant from = toInstant(validFrom);
        Instant until = validUntil == null ? null : toInstant(validUntil);
        if (until != null && !until.isAfter(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid validity period");
        }
        return new CourseAccess(id, personId, normalizedCourseId, from, until);
    }

    private Instant toInstant(LocalDateTime localDateTime) {
        if (localDateTime == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "validFrom is required");
        }
        ZoneRules rules = CoursesConstants.APPLICATION_TIME_ZONE.getRules();
        List<ZoneOffset> offsets = rules.getValidOffsets(localDateTime);
        if (offsets.size() != 1) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Date and time must be unambiguous in "
                            + CoursesConstants.APPLICATION_TIME_ZONE.getId());
        }
        return localDateTime.toInstant(offsets.getFirst());
    }

    private String validateCourseId(String courseId) {
        if (courseId == null || courseId.isBlank() || courseId.trim().length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid course id");
        }
        return courseId.trim();
    }

    private void validatePersonId(String personId) {
        if (personId == null || personId.isBlank() || personId.length() > 80) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Person id is required");
        }
    }

    private boolean isSuperAdmin(Jwt jwt) {
        List<String> roles = jwt.getClaimAsStringList(CoursesConstants.JWT_ROLES_CLAIM);
        return roles != null && roles.contains(CoursesConstants.SUPER_ADMIN_ROLE);
    }
}
