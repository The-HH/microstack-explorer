package ee.microstack.electricity.persistence;

import ee.microstack.electricity.model.MeasurementPointData;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class MeasurementPointRepository {
    private final MeasurementPointJpaRepository repository;

    public MeasurementPointRepository(MeasurementPointJpaRepository repository) {
        this.repository = repository;
    }

    public Optional<MeasurementPointData> findByEic(String eic) {
        return repository.findByEic(eic).map(entity -> entity.toModel());
    }
}
