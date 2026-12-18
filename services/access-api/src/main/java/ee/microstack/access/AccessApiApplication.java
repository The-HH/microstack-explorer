package ee.microstack.access;

import ee.microstack.starter.web.config.BackendWebConfiguration;
import ee.microstack.starter.web.error.ApiExceptionHandler;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

@SpringBootApplication
@Import({BackendWebConfiguration.class, ApiExceptionHandler.class})
public class AccessApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(AccessApiApplication.class, args);
    }
}
