package ee.microstack.electricity.application;

import ee.microstack.electricity.api.ConsumptionResponse;
import ee.microstack.electricity.api.ConsumptionResponse.DayConsumption;
import ee.microstack.electricity.api.ConsumptionResponse.MeasurementPoint;
import ee.microstack.electricity.api.ConsumptionResponse.MonthConsumption;
import ee.microstack.electricity.api.ConsumptionResponse.YearConsumption;
import ee.microstack.electricity.constants.ElectricityConstants;
import ee.microstack.electricity.model.DailyConsumption;
import ee.microstack.electricity.model.MeasurementPointData;
import ee.microstack.electricity.persistence.ConsumptionRepository;
import ee.microstack.electricity.persistence.MeasurementPointRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class ConsumptionQueryService {
    private final MeasurementPointRepository measurementPointRepository;
    private final ConsumptionRepository consumptionRepository;
    private final Clock clock;

    public ConsumptionQueryService(
            MeasurementPointRepository measurementPointRepository,
            ConsumptionRepository consumptionRepository,
            Clock clock) {
        this.measurementPointRepository = measurementPointRepository;
        this.consumptionRepository = consumptionRepository;
        this.clock = clock;
    }

    public ConsumptionResponse getConsumption(String eic, LocalDate start, LocalDate end) {
        LocalDate today = LocalDate.now(clock);
        if (start == null || end == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Start and end dates are required");
        }
        if (start.isAfter(end)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Start date must not follow end date");
        }
        if (start.isAfter(today) || end.isAfter(today)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Future dates are not allowed");
        }
        LocalDate earliest = LocalDate.of(today.getYear() - 2, 1, 1);
        if (start.isBefore(earliest)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Date range is outside the allowed period");
        }

        MeasurementPointData point =
                measurementPointRepository
                        .findByEic(eic)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Measurement point not found"));
        List<DailyConsumption> rows = consumptionRepository.findByEicAndDateRange(eic, start, end);

        Map<String, Map<String, Map<String, DailyConsumption>>> grouped = new TreeMap<>();
        for (DailyConsumption row : rows) {
            String year = Integer.toString(row.date().getYear());
            String month = row.date().toString().substring(0, 7);
            grouped.computeIfAbsent(year, ignored -> new TreeMap<>())
                    .computeIfAbsent(month, ignored -> new TreeMap<>())
                    .put(row.date().toString(), row);
        }
        Map<String, YearConsumption> years = new TreeMap<>();
        grouped.forEach(
                (year, months) -> {
                    Map<String, MonthConsumption> monthDtos = new TreeMap<>();
                    BigDecimal yearTotal = BigDecimal.ZERO;
                    for (Map.Entry<String, Map<String, DailyConsumption>> monthEntry :
                            months.entrySet()) {
                        Map<String, DayConsumption> dayDtos = new TreeMap<>();
                        BigDecimal monthTotal = BigDecimal.ZERO;
                        for (DailyConsumption row : monthEntry.getValue().values()) {
                            BigDecimal total = roundConsumption(row.total());
                            monthTotal = monthTotal.add(total);
                            Map<String, BigDecimal> hours = new TreeMap<>();
                            for (int hour = 1; hour <= ElectricityConstants.HOURS_PER_DAY; hour++) {
                                hours.put(
                                        String.format("%02d", hour),
                                        roundConsumption(row.hours().get(hour - 1)));
                            }
                            dayDtos.put(row.date().toString(), new DayConsumption(total, hours));
                        }
                        yearTotal = yearTotal.add(monthTotal);
                        monthDtos.put(
                                monthEntry.getKey(), new MonthConsumption(monthTotal, dayDtos));
                    }
                    years.put(year, new YearConsumption(yearTotal, monthDtos));
                });
        return new ConsumptionResponse(
                new MeasurementPoint(point.id(), point.eic(), point.name(), point.location()),
                start,
                end,
                years);
    }

    private BigDecimal roundConsumption(BigDecimal value) {
        return value.setScale(ElectricityConstants.CONSUMPTION_SCALE, RoundingMode.HALF_UP);
    }
}
