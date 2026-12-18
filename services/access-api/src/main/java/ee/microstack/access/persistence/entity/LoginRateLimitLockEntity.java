package ee.microstack.access.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "login_rate_limit_lock")
public class LoginRateLimitLockEntity {
    @Id
    @Column(name = "lock_id", nullable = false)
    private Integer id;

    protected LoginRateLimitLockEntity() {}
}
