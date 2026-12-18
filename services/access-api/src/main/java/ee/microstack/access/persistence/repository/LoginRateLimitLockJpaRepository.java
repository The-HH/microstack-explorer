package ee.microstack.access.persistence.repository;

import ee.microstack.access.persistence.entity.LoginRateLimitLockEntity;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LoginRateLimitLockJpaRepository
        extends JpaRepository<LoginRateLimitLockEntity, Integer> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select rateLimitLock from LoginRateLimitLockEntity rateLimitLock "
                    + "where rateLimitLock.id = :id")
    Optional<LoginRateLimitLockEntity> findByIdForUpdate(@Param("id") Integer id);
}
