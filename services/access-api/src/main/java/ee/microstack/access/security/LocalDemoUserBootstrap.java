package ee.microstack.access.security;

import ee.microstack.access.model.UserRole;
import ee.microstack.access.persistence.entity.AccessUserEntity;
import ee.microstack.access.persistence.repository.AccessUserJpaRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Component
@Profile("local")
@Order(Ordered.LOWEST_PRECEDENCE)
@RequiredArgsConstructor
public class LocalDemoUserBootstrap implements ApplicationRunner {
    private static final DemoUser[] DEMO_USERS = {
        new DemoUser("b7f2d9e3-7d5a-4d0e-8a1b-000000000002", "demo1"),
        new DemoUser("b7f2d9e3-7d5a-4d0e-8a1b-000000000003", "demo2")
    };

    private final AccessUserJpaRepository users;
    private final PasswordEncoder passwordEncoder;

    @Value("${security.local-demo-users.password:demo-password}")
    private String password;

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        for (DemoUser demoUser : DEMO_USERS) {
            if (users.findByUsername(demoUser.username()).isEmpty()) {
                users.save(
                        new AccessUserEntity(
                                demoUser.subject(),
                                demoUser.username(),
                                passwordEncoder.encode(password),
                                UserRole.USER));
            }
        }
        log.info("Local demo users are available for development and API testing");
    }

    private record DemoUser(String subject, String username) {}
}
