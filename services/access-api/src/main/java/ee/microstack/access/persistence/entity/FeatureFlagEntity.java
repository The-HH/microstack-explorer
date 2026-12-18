package ee.microstack.access.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "feature_flag")
@Getter
@Setter
@NoArgsConstructor
public class FeatureFlagEntity {
    @Id
    @Column(name = "feature_key", length = 32)
    private String featureKey;

    @Column(nullable = false)
    private boolean enabled;
}
