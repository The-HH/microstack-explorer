package ee.microstack.electricity.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

public record ConsumptionResponse(
        MeasurementPoint measurementPoint,
        LocalDate startDate,
        LocalDate endDate,
        Map<String, YearConsumption> consumptionByYears) {
    public record MeasurementPoint(long id, String eic, String name, String location) {}

    public record YearConsumption(
            BigDecimal consumptionSum, Map<String, MonthConsumption> consumptionByMonths) {}

    public record MonthConsumption(
            BigDecimal consumptionSum, Map<String, DayConsumption> consumptionByDays) {}

    public record DayConsumption(
            BigDecimal consumptionSum, Map<String, BigDecimal> hourConsumptionIntervals) {}
}
