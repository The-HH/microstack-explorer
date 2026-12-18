package ee.microstack.access.api;

import static ee.microstack.access.constants.AccessApiConstants.API_FEATURES_PATH;

import ee.microstack.access.application.AccessService;
import ee.microstack.access.model.FeatureFlag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping(API_FEATURES_PATH)
public class FeatureFlagController {
    private final AccessService accessService;

    @GetMapping
    public List<FeatureFlag> list(@AuthenticationPrincipal Jwt jwt) {
        accessService.requireSuperAdmin(jwt.getSubject());
        return accessService.featureFlags();
    }

    @PutMapping("/{featureKey}")
    public FeatureFlag update(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String featureKey,
            @Valid @RequestBody UpdateFeatureFlagRequest request) {
        accessService.requireSuperAdmin(jwt.getSubject());
        return accessService.updateFeatureFlag(featureKey, request.enabled());
    }

    public record UpdateFeatureFlagRequest(@NotNull Boolean enabled) {}
}
