package ee.microstack.access.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import ee.microstack.access.model.AccessUser;
import ee.microstack.access.model.UserRole;
import ee.microstack.access.persistence.AccessPersistenceAdapter;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class AccessServiceTest {
    private static final Instant NOW = Instant.parse("2026-11-24T10:00:00Z");

    @Test
    void allowedFeaturesReturnsGloballyEnabledFeatureKeys() {
        AccessPersistenceAdapter persistence = mock(AccessPersistenceAdapter.class);
        AccessService service = new AccessService(persistence);
        when(persistence.findEnabledFeatureKeys()).thenReturn(List.of("courses"));

        List<String> features = service.allowedFeatures();

        assertEquals(List.of("courses"), features);
        verify(persistence).findEnabledFeatureKeys();
    }

    @Test
    void allowsSuperAdminToAccessAdminOperations() {
        AccessPersistenceAdapter persistence = mock(AccessPersistenceAdapter.class);
        AccessService service = new AccessService(persistence);
        when(persistence.findUser("admin"))
                .thenReturn(Optional.of(new AccessUser("admin", UserRole.SUPER_ADMIN)));

        service.requireSuperAdmin("admin");

        verify(persistence).findUser("admin");
        verifyNoMoreInteractions(persistence);
    }

    @Test
    void rejectsUnknownGlobalFeatureFlagKeys() {
        AccessPersistenceAdapter persistence = mock(AccessPersistenceAdapter.class);
        AccessService service = new AccessService(persistence);
        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.updateFeatureFlag("unknown", true));
        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
    }

    @Test
    void returnsNotFoundWhenRequestedUserDoesNotExist() {
        AccessPersistenceAdapter persistence = mock(AccessPersistenceAdapter.class);
        AccessService service = new AccessService(persistence);
        when(persistence.findUser("missing")).thenReturn(Optional.empty());

        ResponseStatusException exception =
                assertThrows(ResponseStatusException.class, () -> service.requireUser("missing"));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
        verify(persistence).findUser("missing");
    }

    @Test
    void rejectsRegularUserFromAdminOperations() {
        AccessPersistenceAdapter persistence = mock(AccessPersistenceAdapter.class);
        AccessService service = new AccessService(persistence);
        when(persistence.findUser("user-1"))
                .thenReturn(Optional.of(new AccessUser("user-1", UserRole.USER)));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class, () -> service.requireSuperAdmin("user-1"));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
    }
}
