package ee.microstack.electricity.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import ee.microstack.electricity.persistence.ConsumptionRepository;
import ee.microstack.electricity.persistence.MeasurementPointRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class ConsumptionQueryServiceTest {
    private static final ZoneId TALLINN = ZoneId.of("Europe/Tallinn");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);

    private final MeasurementPointRepository measurementPoints =
            mock(MeasurementPointRepository.class);
    private final ConsumptionRepository consumption = mock(ConsumptionRepository.class);
    private final ConsumptionQueryService service =
            new ConsumptionQueryService(
                    measurementPoints,
                    consumption,
                    Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), TALLINN));

    @ParameterizedTest(name = "rejects invalid range: {0}")
    @MethodSource("invalidRanges")
    void rejectsInvalidDateRangesBeforeQueryingDatabase(
            String description, LocalDate start, LocalDate end, String expectedReason) {
        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.getConsumption("EIC-1", start, end));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        assertEquals(expectedReason, exception.getReason());
        verifyNoInteractions(measurementPoints, consumption);
    }

    private static Stream<Arguments> invalidRanges() {
        return Stream.of(
                Arguments.of("missing start", null, TODAY, "Start and end dates are required"),
                Arguments.of(
                        "reversed",
                        TODAY,
                        TODAY.minusDays(1),
                        "Start date must not follow end date"),
                Arguments.of(
                        "future end",
                        TODAY.minusDays(1),
                        TODAY.plusDays(1),
                        "Future dates are not allowed"),
                Arguments.of(
                        "range starts before allowed period",
                        LocalDate.of(2023, 12, 31),
                        LocalDate.of(2024, 1, 2),
                        "Date range is outside the allowed period"));
    }
}
