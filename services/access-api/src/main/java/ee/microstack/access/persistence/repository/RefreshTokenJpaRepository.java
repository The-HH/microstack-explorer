package ee.microstack.access.persistence.repository;

import ee.microstack.access.persistence.entity.RefreshTokenEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface RefreshTokenJpaRepository extends JpaRepository<RefreshTokenEntity, String> {
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from RefreshTokenEntity token where token.expiresAt <= :now")
    int deleteExpired(@Param("now") Instant now);

    int deleteBySubject(String subject);

    @Transactional
    int deleteBySubjectIn(Collection<String> subjects);

    @Transactional(readOnly = true)
    Optional<RefreshTokenEntity> findBySubject(String subject);

    boolean existsBySubjectAndSessionIdAndExpiresAtAfter(
            String subject, String sessionId, Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select token from RefreshTokenEntity token "
                    + "where token.tokenHash = :tokenHash and token.expiresAt > :now")
    Optional<RefreshTokenEntity> findCurrentForUpdate(
            @Param("tokenHash") String tokenHash, @Param("now") Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select token from RefreshTokenEntity token "
                    + "where token.previousTokenHash = :tokenHash "
                    + "and token.previousTokenValidUntil > :now and token.expiresAt > :now")
    Optional<RefreshTokenEntity> findPreviousForUpdate(
            @Param("tokenHash") String tokenHash, @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    "update refresh_token "
                            + "set previous_token_hash = token_hash, "
                            + "previous_token_valid_until = :previousValidUntil, "
                            + "token_hash = :replacementHash, expires_at = :expiresAt "
                            + "where token_hash = :currentHash",
            nativeQuery = true)
    int rotate(
            @Param("currentHash") String currentHash,
            @Param("replacementHash") String replacementHash,
            @Param("previousValidUntil") Instant previousValidUntil,
            @Param("expiresAt") Instant expiresAt);

    @Modifying
    @Query(
            "delete from RefreshTokenEntity token "
                    + "where token.tokenHash = :tokenHash or token.previousTokenHash = :tokenHash")
    int deleteByCurrentOrPreviousHash(@Param("tokenHash") String tokenHash);
}
