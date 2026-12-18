package ee.microstack.electricity.api;

import ee.microstack.electricity.application.ElectricityService;
import ee.microstack.electricity.constants.ElectricityConstants;
import ee.microstack.electricity.model.EicAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users/{subject}/eic-access")
public class EicAccessAdminController {
    private final ElectricityService electricityService;
    private final Clock clock;

    public EicAccessAdminController(ElectricityService electricityService, Clock clock) {
        this.electricityService = electricityService;
        this.clock = clock;
    }

    @GetMapping
    public List<EicAccessResponse> list(
            @AuthenticationPrincipal Jwt jwt, @PathVariable String subject) {
        electricityService.requireSuperAdmin(jwt);
        return electricityService.accessesFor(subject).stream().map(this::toResponse).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EicAccessResponse create(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String subject,
            @Valid @RequestBody EicAccessRequest request) {
        electricityService.requireSuperAdmin(jwt);
        return toResponse(
                electricityService.grantAccess(
                        subject, request.eic(), request.validFrom(), request.validUntil()));
    }

    @PutMapping("/{accessId}")
    public EicAccessResponse update(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String subject,
            @PathVariable long accessId,
            @Valid @RequestBody EicAccessRequest request) {
        electricityService.requireSuperAdmin(jwt);
        return toResponse(
                electricityService.updateAccess(
                        subject,
                        accessId,
                        request.eic(),
                        request.validFrom(),
                        request.validUntil()));
    }

    @DeleteMapping("/{accessId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String subject,
            @PathVariable long accessId) {
        electricityService.requireSuperAdmin(jwt);
        electricityService.revokeAccess(subject, accessId);
    }

    private EicAccessResponse toResponse(EicAccess access) {
        Instant now = clock.instant();
        return new EicAccessResponse(
                access.id(),
                access.personId(),
                access.eic(),
                access.validFrom().atZone(ElectricityConstants.LOCAL_TIME_ZONE).toLocalDateTime(),
                access.validUntil() == null
                        ? null
                        : access.validUntil()
                                .atZone(ElectricityConstants.LOCAL_TIME_ZONE)
                                .toLocalDateTime(),
                status(access.validFrom(), access.validUntil(), now));
    }

    private String status(Instant validFrom, Instant validUntil, Instant now) {
        if (now.isBefore(validFrom)) return "UPCOMING";
        if (validUntil != null && !now.isBefore(validUntil)) return "EXPIRED";
        return "ACTIVE";
    }

    public record EicAccessRequest(
            @NotBlank String eic, @NotNull LocalDateTime validFrom, LocalDateTime validUntil) {}

    public record EicAccessResponse(
            long id,
            String subject,
            String eic,
            LocalDateTime validFrom,
            LocalDateTime validUntil,
            String status) {}
}
