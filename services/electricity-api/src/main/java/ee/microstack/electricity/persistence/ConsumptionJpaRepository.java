package ee.microstack.electricity.persistence;

import ee.microstack.electricity.persistence.entity.ConsumptionEntity;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConsumptionJpaRepository extends JpaRepository<ConsumptionEntity, Long> {
    List<ConsumptionEntity> findByEicAndConsumptionDateBetweenOrderByConsumptionDateAsc(
            String eic, LocalDate start, LocalDate end);
}
