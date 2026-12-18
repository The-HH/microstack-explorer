package ee.microstack.access.persistence.repository;

import ee.microstack.access.persistence.entity.AccessUserEntity;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccessUserJpaRepository extends JpaRepository<AccessUserEntity, String> {
    Optional<AccessUserEntity> findByUsername(String username);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select account from AccessUserEntity account where account.subject = :subject")
    Optional<AccessUserEntity> findBySubjectForUpdate(@Param("subject") String subject);

    List<AccessUserEntity> findAllByOrderByUsernameAsc();
}
