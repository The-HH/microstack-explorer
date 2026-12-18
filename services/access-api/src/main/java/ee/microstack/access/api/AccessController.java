package ee.microstack.access.api;

import static ee.microstack.access.constants.AccessApiConstants.API_USERS_PATH;

import ee.microstack.access.application.AccessService;
import ee.microstack.access.model.AccessUser;
import ee.microstack.access.model.UserRole;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequiredArgsConstructor
@RequestMapping(API_USERS_PATH)
public class AccessController {
    private final AccessService accessService;

    @GetMapping("/me")
    public AccessUser currentUser(@AuthenticationPrincipal Jwt jwt) {
        return accessService.requireUser(jwt.getSubject());
    }

    @GetMapping("/me/features")
    public List<String> currentUserFeatures(@AuthenticationPrincipal Jwt jwt) {
        accessService.requireUser(jwt.getSubject());
        return accessService.allowedFeatures();
    }

    @GetMapping("/{subject}")
    public AccessUser userBySubject(
            @AuthenticationPrincipal Jwt jwt, @PathVariable String subject) {
        AccessUser requester = accessService.requireUser(jwt.getSubject());
        if (!requester.subject().equals(subject) && requester.role() != UserRole.SUPER_ADMIN) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Only super admins can query another user");
        }
        return accessService.requireUser(subject);
    }
}
