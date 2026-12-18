package ee.microstack.access.persistence;

import ee.microstack.access.application.AdminUser;
import ee.microstack.access.model.AccessUser;
import ee.microstack.access.model.FeatureFlag;
import ee.microstack.access.persistence.entity.AccessUserEntity;
import ee.microstack.access.persistence.entity.FeatureFlagEntity;
import ee.microstack.access.persistence.repository.AccessUserJpaRepository;
import ee.microstack.access.persistence.repository.FeatureFlagJpaRepository;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class AccessPersistenceAdapter {
    private final AccessUserJpaRepository users;
    private final FeatureFlagJpaRepository featureFlags;

    public List<FeatureFlag> findFeatureFlags() {
        return featureFlags.findAllByOrderByFeatureKeyAsc().stream()
                .map(entity -> new FeatureFlag(entity.getFeatureKey(), entity.isEnabled()))
                .toList();
    }

    public FeatureFlag saveFeatureFlag(String featureKey, boolean enabled) {
        var entity = featureFlags.findById(featureKey).orElseThrow();
        entity.setEnabled(enabled);
        var saved = featureFlags.save(entity);
        return new FeatureFlag(saved.getFeatureKey(), saved.isEnabled());
    }

    public List<String> findEnabledFeatureKeys() {
        return featureFlags.findAllByOrderByFeatureKeyAsc().stream()
                .filter(FeatureFlagEntity::isEnabled)
                .map(FeatureFlagEntity::getFeatureKey)
                .toList();
    }

    public Optional<AccessUser> findUser(String subject) {
        return users.findById(subject).map(this::toDomain);
    }

    public List<AdminUser> findAdminUsers() {
        return users.findAllByOrderByUsernameAsc().stream()
                .map(user -> new AdminUser(user.getSubject(), user.getUsername(), user.getRole()))
                .toList();
    }

    private AccessUser toDomain(AccessUserEntity entity) {
        return new AccessUser(entity.getSubject(), entity.getRole());
    }
}
