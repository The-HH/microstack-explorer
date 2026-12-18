package ee.microstack.electricity.persistence;

import ee.microstack.electricity.persistence.entity.MeasurementPointEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MeasurementPointJpaRepository extends JpaRepository<MeasurementPointEntity, Long> {
    Optional<MeasurementPointEntity> findByEic(String eic);
}
