package ee.microstack.access.api;

import static ee.microstack.access.constants.AccessApiConstants.API_ADMIN_USERS_PATH;

import ee.microstack.access.application.AccessService;
import ee.microstack.access.application.AdminUser;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping(API_ADMIN_USERS_PATH)
public class AdminUsersController {
    private final AccessService accessService;

    @GetMapping
    public List<AdminUser> users(@AuthenticationPrincipal Jwt jwt) {
        accessService.requireSuperAdmin(jwt.getSubject());
        return accessService.adminUsers();
    }
}
