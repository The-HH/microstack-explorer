package ee.microstack.access.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "refresh_token")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RefreshTokenEntity {
    @Id
    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    @Column(nullable = false, length = 255)
    private String subject;

    @Column(name = "session_id", nullable = false, length = 36, unique = true)
    private String sessionId;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "previous_token_hash", length = 64)
    private String previousTokenHash;

    @Column(name = "previous_token_valid_until")
    private Instant previousTokenValidUntil;

    public RefreshTokenEntity(
            String tokenHash, String subject, String sessionId, Instant expiresAt) {
        this.tokenHash = tokenHash;
        this.subject = subject;
        this.sessionId = sessionId;
        this.expiresAt = expiresAt;
    }
}
