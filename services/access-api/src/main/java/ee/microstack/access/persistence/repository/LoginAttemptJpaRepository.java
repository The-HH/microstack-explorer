package ee.microstack.access.persistence.repository;

import ee.microstack.access.persistence.entity.LoginAttemptEntity;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LoginAttemptJpaRepository extends JpaRepository<LoginAttemptEntity, String> {
    long countByUsernameKeyAndAttemptedAtAfter(String usernameKey, Instant attemptedAt);

    long countByIpKeyAndAttemptedAtAfter(String ipKey, Instant attemptedAt);

    @Modifying
    @Query("delete from LoginAttemptEntity attempt where attempt.attemptedAt <= :cutoff")
    int deleteExpired(@Param("cutoff") Instant cutoff);
}
