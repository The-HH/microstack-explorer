package ee.microstack.electricity.persistence;

import ee.microstack.electricity.persistence.entity.EicAccessEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EicAccessJpaRepository extends JpaRepository<EicAccessEntity, Long> {
    Optional<EicAccessEntity> findByIdAndPersonId(long id, String personId);

    List<EicAccessEntity> findByPersonIdOrderByEicAscValidFromAscIdAsc(String personId);

    @Query(
            """
            select count(access) from EicAccessEntity access
            where access.personId = :personId and access.eic = :eic
              and access.validFrom <= :now
              and (access.validUntil is null or access.validUntil > :now)
            """)
    long countCurrentRights(
            @Param("personId") String personId,
            @Param("eic") String eic,
            @Param("now") Instant now);

    @Query(
            """
            select distinct access.eic from EicAccessEntity access
            where access.personId = :personId
              and access.validFrom <= :now
              and (access.validUntil is null or access.validUntil > :now)
            order by access.eic
            """)
    List<String> findCurrentEics(@Param("personId") String personId, @Param("now") Instant now);
}
