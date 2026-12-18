package ee.microstack.access.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ee.microstack.access.model.UserRole;
import ee.microstack.access.persistence.entity.AccessUserEntity;
import ee.microstack.access.persistence.repository.AccessUserJpaRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.ApplicationArguments;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class InitialAdminBootstrapTest {
    @Mock private AccessUserJpaRepository users;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private ApplicationArguments arguments;

    @Test
    void createsSuperAdminWithEncodedPasswordInEmptyDatabase() {
        String password = "a-long-bootstrap-password-9Nw7!";
        InitialAdminBootstrap bootstrap =
                new InitialAdminBootstrap(users, passwordEncoder, "first-admin", password);
        when(users.count()).thenReturn(0L);
        when(passwordEncoder.encode(password)).thenReturn("encoded-password");

        bootstrap.run(arguments);

        ArgumentCaptor<AccessUserEntity> captor = ArgumentCaptor.forClass(AccessUserEntity.class);
        verify(users).save(captor.capture());
        AccessUserEntity created = captor.getValue();
        assertFalse(created.getSubject().isBlank());
        assertEquals("first-admin", created.getUsername());
        assertEquals("encoded-password", created.getPasswordHash());
        assertEquals(UserRole.SUPER_ADMIN, created.getRole());
        verify(passwordEncoder).encode(password);
    }

    @Test
    void leavesNonEmptyDatabaseUntouched() {
        InitialAdminBootstrap bootstrap =
                new InitialAdminBootstrap(
                        users, passwordEncoder, "first-admin", "a-long-bootstrap-password-9Nw7!");
        when(users.count()).thenReturn(1L);

        bootstrap.run(arguments);

        verify(users, never()).save(any(AccessUserEntity.class));
        verify(passwordEncoder, never()).encode(anyString());
    }

    @Test
    void rejectsIncompleteOrWeakBootstrapConfiguration() {
        InitialAdminBootstrap missingPassword =
                new InitialAdminBootstrap(users, passwordEncoder, "first-admin", " ");
        InitialAdminBootstrap weakPassword =
                new InitialAdminBootstrap(users, passwordEncoder, "first-admin", "too-short");

        assertThrows(IllegalStateException.class, () -> missingPassword.run(arguments));
        assertThrows(IllegalStateException.class, () -> weakPassword.run(arguments));
        verify(users, never()).count();
        verify(users, never()).save(any(AccessUserEntity.class));
    }

    @Test
    void doesNothingWhenBootstrapIsNotConfigured() {
        InitialAdminBootstrap bootstrap = new InitialAdminBootstrap(users, passwordEncoder, "", "");

        bootstrap.run(arguments);

        verify(users, never()).count();
        verify(users, never()).save(any(AccessUserEntity.class));
    }
}
