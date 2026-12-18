package ee.microstack.courses.persistence;

import ee.microstack.courses.persistence.entity.CourseAccessEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CourseAccessJpaRepository extends JpaRepository<CourseAccessEntity, Long> {
    Optional<CourseAccessEntity> findByIdAndPersonId(long id, String personId);

    List<CourseAccessEntity> findByPersonIdOrderByCourseIdAscValidFromAscIdAsc(String personId);

    @Query(
            """
            select distinct access.courseId from CourseAccessEntity access
            where access.personId = :personId and access.validFrom <= :now
              and (access.validUntil is null or access.validUntil > :now)
            order by access.courseId
            """)
    List<String> findCurrentCourseIds(
            @Param("personId") String personId, @Param("now") Instant now);

    @Query(
            """
            select count(access) from CourseAccessEntity access
            where access.personId = :personId and access.courseId = :courseId
              and access.validFrom <= :now
              and (access.validUntil is null or access.validUntil > :now)
            """)
    long countCurrentRights(
            @Param("personId") String personId,
            @Param("courseId") String courseId,
            @Param("now") Instant now);
}
