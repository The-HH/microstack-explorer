package ee.microstack.access.application;

import ee.microstack.access.model.AccessUser;
import ee.microstack.access.model.FeatureFlag;
import ee.microstack.access.model.FeatureKey;
import ee.microstack.access.model.UserRole;
import ee.microstack.access.persistence.AccessPersistenceAdapter;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AccessService {
    private final AccessPersistenceAdapter repository;

    public AccessUser requireUser(String subject) {
        return repository
                .findUser(subject)
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    public List<String> allowedFeatures() {
        return repository.findEnabledFeatureKeys();
    }

    public List<FeatureFlag> featureFlags() {
        return repository.findFeatureFlags();
    }

    @Transactional
    public FeatureFlag updateFeatureFlag(String featureKey, boolean enabled) {
        validateFeatureKey(featureKey);
        return repository.saveFeatureFlag(featureKey, enabled);
    }

    public List<AdminUser> adminUsers() {
        return repository.findAdminUsers();
    }

    public void requireSuperAdmin(String subject) {
        if (requireUser(subject).role() != UserRole.SUPER_ADMIN) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Only super admins can access admin endpoints");
        }
    }

    private void validateFeatureKey(String featureKey) {
        try {
            FeatureKey.fromKey(featureKey);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown feature key");
        }
    }
}
