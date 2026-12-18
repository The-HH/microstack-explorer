package ee.microstack.courses.api;

import ee.microstack.courses.application.CourseService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/courses")
public class CoursesController {
    private final CourseService courseService;

    @GetMapping
    public List<String> getCurrentUsersCourses(@AuthenticationPrincipal Jwt jwt) {
        return courseService.currentCourses(jwt);
    }

    @GetMapping("/{courseId}")
    public CourseResponse getCourse(
            @AuthenticationPrincipal Jwt jwt, @PathVariable String courseId) {
        courseService.requireCourseAccess(jwt, courseId);
        return new CourseResponse(courseId, "Dummy course data");
    }

    public record CourseResponse(String courseId, String message) {}
}
