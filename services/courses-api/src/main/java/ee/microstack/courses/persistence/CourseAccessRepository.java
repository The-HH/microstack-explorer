package ee.microstack.courses.persistence;

import ee.microstack.courses.model.CourseAccess;
import ee.microstack.courses.persistence.entity.CourseAccessEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class CourseAccessRepository {
    private final CourseAccessJpaRepository repository;

    public CourseAccessRepository(CourseAccessJpaRepository repository) {
        this.repository = repository;
    }

    public boolean hasCurrentRight(String personId, String courseId, Instant now) {
        return repository.countCurrentRights(personId, courseId, now) > 0;
    }

    public List<String> findCurrentCourseIds(String personId, Instant now) {
        return repository.findCurrentCourseIds(personId, now);
    }

    public List<CourseAccess> findByPerson(String personId) {
        return repository.findByPersonIdOrderByCourseIdAscValidFromAscIdAsc(personId).stream()
                .map(CourseAccessRepository::toModel)
                .toList();
    }

    public CourseAccess create(CourseAccess access) {
        CourseAccessEntity entity =
                repository.save(
                        new CourseAccessEntity(
                                access.personId(),
                                access.courseId(),
                                access.validFrom(),
                                access.validUntil()));
        return toModel(entity);
    }

    public Optional<CourseAccess> update(CourseAccess access) {
        return repository
                .findByIdAndPersonId(access.id(), access.personId())
                .map(
                        entity -> {
                            entity.setCourseId(access.courseId());
                            entity.setValidFrom(access.validFrom());
                            entity.setValidUntil(access.validUntil());
                            return toModel(repository.save(entity));
                        });
    }

    public boolean delete(String personId, long id) {
        return repository
                .findByIdAndPersonId(id, personId)
                .map(
                        entity -> {
                            repository.delete(entity);
                            return true;
                        })
                .orElse(false);
    }

    private static CourseAccess toModel(CourseAccessEntity entity) {
        return new CourseAccess(
                entity.getId(),
                entity.getPersonId(),
                entity.getCourseId(),
                entity.getValidFrom(),
                entity.getValidUntil());
    }
}
