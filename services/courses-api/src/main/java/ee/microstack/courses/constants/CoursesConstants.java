package ee.microstack.courses.constants;

import java.time.ZoneId;

/** Shared domain identifiers and values used by the courses API. */
public final class CoursesConstants {
    public static final String COURSES_FEATURE = "courses";
    public static final String JWT_ROLES_CLAIM = "roles";
    public static final String SUPER_ADMIN_ROLE = "SUPER_ADMIN";

    public static final String ACCESS_STATUS_UPCOMING = "UPCOMING";
    public static final String ACCESS_STATUS_ACTIVE = "ACTIVE";
    public static final String ACCESS_STATUS_EXPIRED = "EXPIRED";

    public static final ZoneId APPLICATION_TIME_ZONE = ZoneId.of("Europe/Tallinn");

    private CoursesConstants() {}
}
