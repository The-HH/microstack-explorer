package ee.microstack.electricity.api;

import ee.microstack.electricity.application.ConsumptionQueryService;
import ee.microstack.electricity.application.ElectricityService;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/electricity")
public class ElectricityController {
    private final ElectricityService electricityService;
    private final ConsumptionQueryService consumptionQueryService;

    @GetMapping("/consumption")
    public ConsumptionResponse getConsumption(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam String eic,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end) {
        electricityService.requireEicAccess(jwt, eic);
        return consumptionQueryService.getConsumption(eic, start, end);
    }

    @GetMapping
    public List<String> getCurrentUsersEics(@AuthenticationPrincipal Jwt jwt) {
        return electricityService.currentEics(jwt);
    }

    @GetMapping("/{eic}")
    public EicResponse getEic(@AuthenticationPrincipal Jwt jwt, @PathVariable String eic) {
        electricityService.requireEicAccess(jwt, eic);
        return new EicResponse(eic);
    }

    public record EicResponse(String eic) {}
}
