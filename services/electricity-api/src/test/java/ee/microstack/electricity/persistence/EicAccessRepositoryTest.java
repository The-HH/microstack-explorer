package ee.microstack.electricity.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ee.microstack.electricity.model.EicAccess;
import ee.microstack.electricity.persistence.entity.EicAccessEntity;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

@DataJpaTest
@ActiveProfiles("test")
@ContextConfiguration(classes = EicAccessRepositoryTest.JpaTestApplication.class)
@Import(EicAccessRepository.class)
class EicAccessRepositoryTest {
    @Autowired private EicAccessRepository repository;

    @Test
    void checksHalfOpenRightsAndMapsStoredUtcTimestamps() {
        Instant validFrom = Instant.parse("2026-01-01T10:00:00Z");
        Instant validUntil = Instant.parse("2026-02-01T10:00:00Z");
        EicAccess access =
                repository.create(new EicAccess(0, "person-1", "EIC-1", validFrom, validUntil));

        assertTrue(repository.hasCurrentRight("person-1", "EIC-1", validFrom));
        assertTrue(repository.hasCurrentRight("person-1", "EIC-1", validUntil.minusNanos(1)));
        assertFalse(repository.hasCurrentRight("person-1", "EIC-1", validUntil));
        assertEquals(List.of(access), repository.findByPerson("person-1"));
    }

    @Test
    void updatesAndDeletesOnlyRightsForTheSpecifiedPerson() {
        EicAccess created =
                repository.create(
                        new EicAccess(
                                0,
                                "person-1",
                                "EIC-1",
                                Instant.parse("2026-01-01T10:00:00Z"),
                                null));
        EicAccess updated =
                new EicAccess(
                        created.id(),
                        "person-1",
                        "EIC-2",
                        Instant.parse("2026-02-01T10:00:00Z"),
                        null);

        assertEquals(updated, repository.update(updated).orElseThrow());
        assertFalse(repository.delete("person-2", created.id()));
        assertTrue(repository.delete("person-1", created.id()));
        assertTrue(repository.findByPerson("person-1").isEmpty());
    }

    @Test
    void listsOnlyCurrentEicsForTheRequestedPerson() {
        Instant now = Instant.parse("2026-02-01T10:00:00Z");
        repository.create(new EicAccess(0, "person-1", "EIC-2", now.minusSeconds(60), null));
        repository.create(new EicAccess(0, "person-1", "EIC-1", now.minusSeconds(60), now));
        repository.create(new EicAccess(0, "person-1", "EIC-3", now.plusSeconds(60), null));
        repository.create(new EicAccess(0, "person-2", "EIC-4", now.minusSeconds(60), null));

        assertEquals(List.of("EIC-2"), repository.findCurrentEics("person-1", now));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @EntityScan(basePackageClasses = EicAccessEntity.class)
    @EnableJpaRepositories(basePackageClasses = EicAccessJpaRepository.class)
    static class JpaTestApplication {}
}
