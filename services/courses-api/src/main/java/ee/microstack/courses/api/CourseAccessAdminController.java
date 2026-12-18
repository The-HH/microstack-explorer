package ee.microstack.courses.api;

import ee.microstack.courses.application.CourseService;
import ee.microstack.courses.constants.CoursesConstants;
import ee.microstack.courses.model.CourseAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users/{subject}/course-access")
public class CourseAccessAdminController {
    private final CourseService courseService;
    private final Clock clock;

    public CourseAccessAdminController(CourseService courseService, Clock clock) {
        this.courseService = courseService;
        this.clock = clock;
    }

    @GetMapping
    public List<CourseAccessResponse> list(
            @AuthenticationPrincipal Jwt jwt, @PathVariable String subject) {
        courseService.requireSuperAdmin(jwt);
        return courseService.accessesFor(subject).stream().map(this::toResponse).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CourseAccessResponse create(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String subject,
            @Valid @RequestBody CourseAccessRequest request) {
        courseService.requireSuperAdmin(jwt);
        return toResponse(
                courseService.grantAccess(
                        subject, request.courseId(), request.validFrom(), request.validUntil()));
    }

    @PutMapping("/{accessId}")
    public CourseAccessResponse update(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String subject,
            @PathVariable long accessId,
            @Valid @RequestBody CourseAccessRequest request) {
        courseService.requireSuperAdmin(jwt);
        return toResponse(
                courseService.updateAccess(
                        subject,
                        accessId,
                        request.courseId(),
                        request.validFrom(),
                        request.validUntil()));
    }

    @DeleteMapping("/{accessId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String subject,
            @PathVariable long accessId) {
        courseService.requireSuperAdmin(jwt);
        courseService.revokeAccess(subject, accessId);
    }

    private CourseAccessResponse toResponse(CourseAccess access) {
        Instant now = clock.instant();
        return new CourseAccessResponse(
                access.id(),
                access.personId(),
                access.courseId(),
                access.validFrom().atZone(CoursesConstants.APPLICATION_TIME_ZONE).toLocalDateTime(),
                access.validUntil() == null
                        ? null
                        : access.validUntil()
                                .atZone(CoursesConstants.APPLICATION_TIME_ZONE)
                                .toLocalDateTime(),
                status(access.validFrom(), access.validUntil(), now));
    }

    private String status(Instant validFrom, Instant validUntil, Instant now) {
        if (now.isBefore(validFrom)) return CoursesConstants.ACCESS_STATUS_UPCOMING;
        if (validUntil != null && !now.isBefore(validUntil)) {
            return CoursesConstants.ACCESS_STATUS_EXPIRED;
        }
        return CoursesConstants.ACCESS_STATUS_ACTIVE;
    }

    public record CourseAccessRequest(
            @NotBlank String courseId,
            @NotNull LocalDateTime validFrom,
            LocalDateTime validUntil) {}

    public record CourseAccessResponse(
            long id,
            String subject,
            String courseId,
            LocalDateTime validFrom,
            LocalDateTime validUntil,
            String status) {}
}
