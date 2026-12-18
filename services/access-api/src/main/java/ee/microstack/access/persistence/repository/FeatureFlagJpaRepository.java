package ee.microstack.access.persistence.repository;

import ee.microstack.access.persistence.entity.FeatureFlagEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FeatureFlagJpaRepository extends JpaRepository<FeatureFlagEntity, String> {
    java.util.List<FeatureFlagEntity> findAllByOrderByFeatureKeyAsc();
}
