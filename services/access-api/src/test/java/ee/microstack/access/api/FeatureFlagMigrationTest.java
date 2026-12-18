package ee.microstack.access.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ee.microstack.access.persistence.repository.FeatureFlagJpaRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(
        properties =
                "spring.datasource.url=jdbc:h2:mem:feature-flag-migration-test;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE")
@ActiveProfiles("test")
class FeatureFlagMigrationTest {
    @Autowired private FeatureFlagJpaRepository featureFlags;

    @Autowired private JdbcTemplate jdbcTemplate;

    @Test
    void createsAllSupportedFeatureFlagsEnabledByDefault() {
        var flags = featureFlags.findAllByOrderByFeatureKeyAsc();

        assertEquals(
                List.of("courses", "electricity", "garfield"),
                flags.stream().map(flag -> flag.getFeatureKey()).toList());
        assertTrue(flags.stream().allMatch(flag -> flag.isEnabled()));
        assertEquals(
                0,
                jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME = 'PERSON_FEATURE_ACCESS'",
                        Integer.class));
    }
}
