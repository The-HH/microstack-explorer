package ee.microstack.electricity.persistence;

import ee.microstack.electricity.model.EicAccess;
import ee.microstack.electricity.persistence.entity.EicAccessEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class EicAccessRepository {
    private final EicAccessJpaRepository repository;

    public EicAccessRepository(EicAccessJpaRepository repository) {
        this.repository = repository;
    }

    public boolean hasCurrentRight(String personId, String eic, Instant now) {
        return repository.countCurrentRights(personId, eic, now) > 0;
    }

    public List<String> findCurrentEics(String personId, Instant now) {
        return repository.findCurrentEics(personId, now);
    }

    public List<EicAccess> findByPerson(String personId) {
        return repository.findByPersonIdOrderByEicAscValidFromAscIdAsc(personId).stream()
                .map(EicAccessRepository::toModel)
                .toList();
    }

    public EicAccess create(EicAccess access) {
        EicAccessEntity entity =
                repository.save(
                        new EicAccessEntity(
                                access.personId(),
                                access.eic(),
                                access.validFrom(),
                                access.validUntil()));
        return toModel(entity);
    }

    public Optional<EicAccess> update(EicAccess access) {
        return repository
                .findByIdAndPersonId(access.id(), access.personId())
                .map(
                        entity -> {
                            entity.setEic(access.eic());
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

    private static EicAccess toModel(EicAccessEntity entity) {
        return new EicAccess(
                entity.getId(),
                entity.getPersonId(),
                entity.getEic(),
                entity.getValidFrom(),
                entity.getValidUntil());
    }
}
