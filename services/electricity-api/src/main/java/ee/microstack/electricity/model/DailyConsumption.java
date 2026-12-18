package ee.microstack.electricity.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record DailyConsumption(LocalDate date, List<BigDecimal> hours, BigDecimal total) {}
