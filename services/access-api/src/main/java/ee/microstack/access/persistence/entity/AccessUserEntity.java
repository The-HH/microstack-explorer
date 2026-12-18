package ee.microstack.access.persistence.entity;

import ee.microstack.access.model.UserRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "app_user")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AccessUserEntity {
    @Id
    @Column(nullable = false, length = 255)
    private String subject;

    @Column(nullable = false, unique = true, length = 120)
    private String username;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole role;

    public AccessUserEntity(String subject, String username, String passwordHash, UserRole role) {
        this.subject = subject;
        this.username = username;
        this.passwordHash = passwordHash;
        this.role = role;
    }
}
