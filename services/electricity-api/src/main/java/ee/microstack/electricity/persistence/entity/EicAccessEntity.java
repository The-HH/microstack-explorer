package ee.microstack.electricity.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "person_eic_access")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EicAccessEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "person_id", nullable = false, length = 80)
    private String personId;

    @Column(name = "eic", nullable = false, length = 64)
    private String eic;

    @Column(name = "valid_from", nullable = false)
    private Instant validFrom;

    @Column(name = "valid_until")
    private Instant validUntil;

    public EicAccessEntity(String personId, String eic, Instant validFrom, Instant validUntil) {
        this.personId = personId;
        this.eic = eic;
        this.validFrom = validFrom;
        this.validUntil = validUntil;
    }
}
