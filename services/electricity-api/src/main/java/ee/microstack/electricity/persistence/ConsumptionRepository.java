package ee.microstack.electricity.persistence;

import ee.microstack.electricity.model.DailyConsumption;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class ConsumptionRepository {
    private final ConsumptionJpaRepository repository;

    public ConsumptionRepository(ConsumptionJpaRepository repository) {
        this.repository = repository;
    }

    public List<DailyConsumption> findByEicAndDateRange(
            String eic, LocalDate start, LocalDate end) {
        return repository
                .findByEicAndConsumptionDateBetweenOrderByConsumptionDateAsc(eic, start, end)
                .stream()
                .map(entity -> entity.toModel())
                .toList();
    }
}
