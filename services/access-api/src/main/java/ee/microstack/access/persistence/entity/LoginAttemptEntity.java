package ee.microstack.access.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "login_attempt")
public class LoginAttemptEntity {
    @Id
    @Column(name = "attempt_id", nullable = false, length = 36)
    private String attemptId;

    @Column(name = "ip_key", nullable = false, length = 64)
    private String ipKey;

    @Column(name = "username_key", nullable = false, length = 64)
    private String usernameKey;

    @Column(name = "attempted_at", nullable = false)
    private Instant attemptedAt;

    protected LoginAttemptEntity() {}

    public LoginAttemptEntity(
            String attemptId, String ipKey, String usernameKey, Instant attemptedAt) {
        this.attemptId = attemptId;
        this.ipKey = ipKey;
        this.usernameKey = usernameKey;
        this.attemptedAt = attemptedAt;
    }
}
