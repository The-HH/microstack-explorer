package ee.microstack.access.security;

import ee.microstack.access.model.UserRole;
import ee.microstack.access.persistence.entity.AccessUserEntity;
import ee.microstack.access.persistence.repository.AccessUserJpaRepository;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class InitialAdminBootstrap implements ApplicationRunner {
    private final AccessUserJpaRepository users;
    private final PasswordEncoder passwordEncoder;
    private final String username;
    private final String password;

    public InitialAdminBootstrap(
            AccessUserJpaRepository users,
            PasswordEncoder passwordEncoder,
            @Value("${security.bootstrap-admin.username:}") String username,
            @Value("${security.bootstrap-admin.password:}") String password) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.username = username;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        boolean hasUsername = StringUtils.hasText(username);
        boolean hasPassword = StringUtils.hasText(password);
        if (!hasUsername && !hasPassword) {
            return;
        }
        if (!hasUsername || !hasPassword) {
            throw new IllegalStateException(
                    "Set both ACCESS_BOOTSTRAP_ADMIN_USERNAME and ACCESS_BOOTSTRAP_ADMIN_PASSWORD");
        }
        if (username.length() > 64 || !username.matches("[A-Za-z0-9._@+-]+")) {
            throw new IllegalStateException("Bootstrap administrator username is invalid");
        }
        int passwordBytes = password.getBytes(StandardCharsets.UTF_8).length;
        if (passwordBytes < 16 || passwordBytes > 72) {
            throw new IllegalStateException(
                    "Bootstrap administrator password must contain 16 to 72 UTF-8 bytes");
        }
        if (users.count() > 0) {
            log.info("Initial administrator bootstrap skipped because the user table is not empty");
            return;
        }

        users.save(
                new AccessUserEntity(
                        UUID.randomUUID().toString(),
                        username,
                        passwordEncoder.encode(password),
                        UserRole.SUPER_ADMIN));
        log.info("Initial SUPER_ADMIN account created from bootstrap configuration");
    }
}
