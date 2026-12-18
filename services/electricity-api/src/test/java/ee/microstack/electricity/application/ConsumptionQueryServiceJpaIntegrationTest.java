package ee.microstack.electricity.application;

import static org.junit.jupiter.api.Assertions.assertEquals;

import ee.microstack.electricity.api.ConsumptionResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class ConsumptionQueryServiceJpaIntegrationTest {
    private static final String EIC = "TEST-CONSUMPTION-EIC";

    @Autowired private ConsumptionQueryService service;

    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void clearFixture() {
        jdbc.update("DELETE FROM consumption WHERE eic = ?", EIC);
        jdbc.update("DELETE FROM measurement_point WHERE eic = ?", EIC);
    }

    @Test
    void mapsAllHoursAndAggregatesConsumptionAcrossDaysMonthsAndYear() {
        jdbc.update(
                "INSERT INTO measurement_point (eic, name, location) VALUES (?, ?, ?)",
                EIC,
                "Test home",
                "Tallinn");
        LocalDate firstDate = LocalDate.of(2026, 10, 31);
        LocalDate secondDate = LocalDate.of(2026, 11, 1);
        insertDailyConsumption(firstDate, 10.1235);
        insertDailyConsumption(secondDate, 20.2344);

        ConsumptionResponse response = service.getConsumption(EIC, firstDate, secondDate);

        assertEquals("Test home", response.measurementPoint().name());
        assertEquals(firstDate, response.startDate());
        assertEquals(secondDate, response.endDate());
        var year = response.consumptionByYears().get("2026");
        assertEquals(new BigDecimal("30.358"), year.consumptionSum());
        assertEquals(2, year.consumptionByMonths().size());

        var october = year.consumptionByMonths().get("2026-10");
        assertEquals(new BigDecimal("10.124"), october.consumptionSum());
        var firstDay = october.consumptionByDays().get("2026-10-31");
        assertEquals(new BigDecimal("10.124"), firstDay.consumptionSum());
        assertEquals(24, firstDay.hourConsumptionIntervals().size());
        for (int hour = 1; hour <= 24; hour++) {
            String hourKey = "%02d".formatted(hour);
            assertEquals(
                    new BigDecimal("%d.001".formatted(hour)),
                    firstDay.hourConsumptionIntervals().get(hourKey),
                    "Unexpected value for interval " + hourKey);
        }

        var november = year.consumptionByMonths().get("2026-11");
        assertEquals(new BigDecimal("20.234"), november.consumptionSum());
        var secondDay = november.consumptionByDays().get("2026-11-01");
        assertEquals(new BigDecimal("20.234"), secondDay.consumptionSum());
        assertEquals(new BigDecimal("24.001"), secondDay.hourConsumptionIntervals().get("24"));
    }

    private void insertDailyConsumption(LocalDate date, double total) {
        String hourColumns =
                IntStream.rangeClosed(1, 24)
                        .mapToObj(hour -> "h%02d".formatted(hour))
                        .collect(Collectors.joining(", "));
        String placeholders = String.join(", ", Collections.nCopies(27, "?"));
        Object[] values = new Object[27];
        values[0] = EIC;
        values[1] = date;
        for (int hour = 1; hour <= 24; hour++) {
            values[hour + 1] = hour + 0.0006;
        }
        values[26] = total;
        jdbc.update(
                "INSERT INTO consumption (eic, consumption_date, "
                        + hourColumns
                        + ", total) VALUES ("
                        + placeholders
                        + ")",
                values);
    }
}
