package ee.microstack.electricity.application;

import ee.microstack.electricity.constants.ElectricityConstants;
import ee.microstack.electricity.model.EicAccess;
import ee.microstack.electricity.persistence.EicAccessRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.zone.ZoneRules;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class ElectricityService {
    private final EicAccessRepository eicAccessRepository;
    private final Clock clock;

    public ElectricityService(EicAccessRepository eicAccessRepository, Clock clock) {
        this.eicAccessRepository = eicAccessRepository;
        this.clock = clock;
    }

    public void requireEicAccess(Jwt jwt, String eic) {
        validateEic(eic);
        if (isSuperAdmin(jwt)) {
            return;
        }
        if (!eicAccessRepository.hasCurrentRight(jwt.getSubject(), eic, clock.instant())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "EIC access denied");
        }
    }

    public List<String> currentEics(Jwt jwt) {
        return eicAccessRepository.findCurrentEics(jwt.getSubject(), clock.instant());
    }

    public void requireSuperAdmin(Jwt jwt) {
        if (!isSuperAdmin(jwt)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Only super admins can manage EIC access");
        }
    }

    public List<EicAccess> accessesFor(String personId) {
        return eicAccessRepository.findByPerson(personId);
    }

    @Transactional
    public EicAccess grantAccess(
            String personId, String eic, LocalDateTime validFrom, LocalDateTime validUntil) {
        EicAccess access = createAccess(0, personId, eic, validFrom, validUntil);
        return eicAccessRepository.create(access);
    }

    @Transactional
    public EicAccess updateAccess(
            String personId,
            long id,
            String eic,
            LocalDateTime validFrom,
            LocalDateTime validUntil) {
        EicAccess access = createAccess(id, personId, eic, validFrom, validUntil);
        return eicAccessRepository
                .update(access)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "EIC access not found"));
    }

    @Transactional
    public void revokeAccess(String personId, long id) {
        if (!eicAccessRepository.delete(personId, id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "EIC access not found");
        }
    }

    private EicAccess createAccess(
            long id,
            String personId,
            String eic,
            LocalDateTime validFrom,
            LocalDateTime validUntil) {
        if (personId == null || personId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Person id is required");
        }
        validateEic(eic);
        Instant from = toInstant(validFrom);
        Instant until = validUntil == null ? null : toInstant(validUntil);
        if (until != null && !until.isAfter(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid validity period");
        }
        return new EicAccess(id, personId, eic.trim(), from, until);
    }

    private Instant toInstant(LocalDateTime localDateTime) {
        if (localDateTime == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "validFrom is required");
        }
        ZoneRules rules = ElectricityConstants.LOCAL_TIME_ZONE.getRules();
        List<ZoneOffset> offsets = rules.getValidOffsets(localDateTime);
        if (offsets.size() != 1) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Date and time must be unambiguous in "
                            + ElectricityConstants.LOCAL_TIME_ZONE.getId());
        }
        return localDateTime.toInstant(offsets.get(0));
    }

    private void validateEic(String eic) {
        if (eic == null || eic.isBlank() || eic.length() > ElectricityConstants.MAX_EIC_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid EIC");
        }
    }

    private boolean isSuperAdmin(Jwt jwt) {
        List<String> roles = jwt.getClaimAsStringList("roles");
        return roles != null && roles.contains(ElectricityConstants.SUPER_ADMIN_ROLE);
    }
}
