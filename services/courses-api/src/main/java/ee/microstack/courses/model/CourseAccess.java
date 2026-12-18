package ee.microstack.courses.model;

import java.time.Instant;

public record CourseAccess(
        long id, String personId, String courseId, Instant validFrom, Instant validUntil) {}
